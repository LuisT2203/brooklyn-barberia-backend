package pe.terandigital.barberia.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import org.springframework.stereotype.Service;

/**
 * Límite de uso en memoria (ventana deslizante) para los endpoints públicos de reserva.
 * No usa X-Forwarded-For: la IP es {@code request.getRemoteAddr()}, igual que el login.
 * El estado vive en el proceso (v1 de un solo nodo) y se puede reiniciar desde las pruebas
 * con {@link #reiniciar()}. Usa el {@link Clock} inyectable para probar sin esperas.
 */
@Service
public class LimiteUsoService {

    private static final int MAX_CLAVES_ANTES_DE_LIMPIAR = 10_000;

    private final Clock reloj;
    private final Object candado = new Object();
    private final Map<String, Registro> registros = new HashMap<>();

    public LimiteUsoService(Clock reloj) {
        this.reloj = reloj;
    }

    /**
     * Registra un intento si la clave no superó el máximo dentro de la ventana.
     *
     * @return 0 si se permite el intento; segundos hasta poder reintentar si se rechaza.
     */
    public long registrarIntento(String ambito, String clave, int maximo, Duration ventana) {
        if (maximo <= 0 || ventana == null || ventana.isZero() || ventana.isNegative()) {
            return 0;
        }
        synchronized (candado) {
            Instant ahora = reloj.instant();
            if (registros.size() >= MAX_CLAVES_ANTES_DE_LIMPIAR) {
                limpiarExpirados(ahora);
            }
            String k = ambito + "|" + (clave == null ? "" : clave);
            Registro registro = registros.get(k);
            if (registro == null || !registro.ventana.equals(ventana)) {
                registro = new Registro(ventana);
                registros.put(k, registro);
            }
            Instant limite = ahora.minus(ventana);
            Iterator<Instant> it = registro.marcas.iterator();
            while (it.hasNext()) {
                if (!it.next().isAfter(limite)) {
                    it.remove();
                } else {
                    break;
                }
            }
            if (registro.marcas.size() >= maximo) {
                Instant primero = registro.marcas.peekFirst();
                return segundosHasta(ahora, primero == null ? ahora.plus(ventana) : primero.plus(ventana));
            }
            registro.marcas.addLast(ahora);
            return 0;
        }
    }

    /** Vacía todo el estado en memoria (pruebas y reinicio controlado). */
    public void reiniciar() {
        synchronized (candado) {
            registros.clear();
        }
    }

    private void limpiarExpirados(Instant ahora) {
        Iterator<Map.Entry<String, Registro>> it = registros.entrySet().iterator();
        while (it.hasNext()) {
            Registro registro = it.next().getValue();
            Instant limite = ahora.minus(registro.ventana);
            while (!registro.marcas.isEmpty() && !registro.marcas.peekFirst().isAfter(limite)) {
                registro.marcas.pollFirst();
            }
            if (registro.marcas.isEmpty()) {
                it.remove();
            }
        }
    }

    private static long segundosHasta(Instant ahora, Instant fin) {
        long milisegundos = Duration.between(ahora, fin).toMillis();
        if (milisegundos <= 0) {
            return 1;
        }
        return (milisegundos + 999) / 1000;
    }

    private static final class Registro {
        private final Duration ventana;
        private final Deque<Instant> marcas = new ArrayDeque<>();

        private Registro(Duration ventana) {
            this.ventana = ventana;
        }
    }
}
