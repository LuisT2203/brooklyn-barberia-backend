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

import pe.terandigital.barberia.config.AppProperties;

import pe.terandigital.barberia.model.Bloqueo;
/**
 * Bloqueo temporal por intentos fallidos de inicio de sesión.
 *
 * <p>Clave: correo normalizado + IP. Se permiten {@code maxIntentos} fallos dentro de la
 * ventana configurada (15 min por defecto). Al alcanzar el umbral se bloquea la clave
 * durante {@code duracionBloqueo} (15 min por defecto) y cualquier intento posterior,
 * incluso con credenciales correctas, recibe 429. Un login exitoso limpia los fallos.
 *
 * <p>El estado vive en memoria del proceso (v1 de un solo nodo) y usa un {@link Clock}
 * inyectable para poder probar el vencimiento sin esperas reales.
 */
@Service
public class IntentosLoginService {

    private static final int MAX_CLAVES_ANTES_DE_LIMPIAR = 10_000;

    private final Clock reloj;
    private final int maxIntentos;
    private final Duration ventana;
    private final Duration bloqueo;
    private final Object candado = new Object();
    private final Map<String, Registro> registros = new HashMap<>();

    public IntentosLoginService(Clock reloj, AppProperties propiedades) {
        this.reloj = reloj;
        AppProperties.Auth auth = propiedades.auth();
        this.maxIntentos = Math.max(1, auth.maxIntentos());
        this.ventana = auth.ventanaIntentos();
        this.bloqueo = auth.duracionBloqueo();
    }

    public static String clave(String correoNormalizado, String ip) {
        return correoNormalizado + "|" + (ip == null ? "" : ip);
    }

    /**
     * @return segundos restantes de bloqueo o 0 si la clave no está bloqueada.
     */
    public long segundosBloqueoRestantes(String clave) {
        synchronized (candado) {
            Instant ahora = reloj.instant();
            Registro registro = registros.get(clave);
            if (registro == null) {
                return 0;
            }
            if (registro.bloqueadoHasta != null) {
                if (ahora.isBefore(registro.bloqueadoHasta)) {
                    return segundosHasta(ahora, registro.bloqueadoHasta);
                }
                registros.remove(clave);
                return 0;
            }
            depurarFallos(registro, ahora);
            if (registro.fallos.isEmpty()) {
                registros.remove(clave);
            }
            return 0;
        }
    }

    /**
     * Registra un fallo. Si con este fallo se alcanza el umbral, activa el bloqueo.
     *
     * @return 0 si aún no hay bloqueo; segundos de bloqueo si este fallo activó el bloqueo
     *         (o si ya estaba activo).
     */
    public long registrarFallo(String clave) {
        synchronized (candado) {
            if (registros.size() >= MAX_CLAVES_ANTES_DE_LIMPIAR) {
                limpiarExpirados(reloj.instant());
            }
            Instant ahora = reloj.instant();
            Registro registro = registros.computeIfAbsent(clave, k -> new Registro());
            if (registro.bloqueadoHasta != null) {
                if (ahora.isBefore(registro.bloqueadoHasta)) {
                    return segundosHasta(ahora, registro.bloqueadoHasta);
                }
                registro.bloqueadoHasta = null;
                registro.fallos.clear();
            }
            depurarFallos(registro, ahora);
            registro.fallos.addLast(ahora);
            if (registro.fallos.size() >= maxIntentos) {
                registro.bloqueadoHasta = ahora.plus(bloqueo);
                registro.fallos.clear();
                return segundosHasta(ahora, registro.bloqueadoHasta);
            }
            return 0;
        }
    }

    /**
     * Un inicio de sesión exitoso reinicia los fallos consecutivos de la clave.
     */
    public void registrarExito(String clave) {
        synchronized (candado) {
            registros.remove(clave);
        }
    }

    /**
     * Vacía todo el estado en memoria. Útil en pruebas.
     */
    public void limpiarTodo() {
        synchronized (candado) {
            registros.clear();
        }
    }

    private void depurarFallos(Registro registro, Instant ahora) {
        Instant limite = ahora.minus(ventana);
        Iterator<Instant> it = registro.fallos.iterator();
        while (it.hasNext()) {
            Instant fallo = it.next();
            if (!fallo.isAfter(limite)) {
                it.remove();
            } else {
                break;
            }
        }
    }

    private void limpiarExpirados(Instant ahora) {
        registros.entrySet().removeIf(entrada -> {
            Registro registro = entrada.getValue();
            if (registro.bloqueadoHasta != null) {
                return !ahora.isBefore(registro.bloqueadoHasta);
            }
            depurarFallos(registro, ahora);
            return registro.fallos.isEmpty();
        });
    }

    private static long segundosHasta(Instant ahora, Instant fin) {
        long milisegundos = Duration.between(ahora, fin).toMillis();
        if (milisegundos <= 0) {
            return 1;
        }
        return (milisegundos + 999) / 1000;
    }

    private static final class Registro {
        private final Deque<Instant> fallos = new ArrayDeque<>();
        private Instant bloqueadoHasta;
    }
}
