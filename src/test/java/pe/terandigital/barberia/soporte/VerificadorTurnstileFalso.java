package pe.terandigital.barberia.soporte;

import java.util.ArrayList;
import java.util.List;

import org.springframework.transaction.support.TransactionSynchronizationManager;

import pe.terandigital.barberia.service.turnstile.VerificadorTurnstile;

/**
 * Verificador Turnstile falso en memoria para pruebas (sin red). Captura token e IP recibidos
 * y permite aceptar o rechazar tokens no vacíos.
 */
public class VerificadorTurnstileFalso implements VerificadorTurnstile {

    private final List<String> llamadas = new ArrayList<>();
    private String ultimaIp;
    private boolean aceptar = true;
    private Boolean transaccionActiva;

    @Override
    public synchronized boolean verificar(String token, String ip) {
        llamadas.add(token);
        ultimaIp = ip;
        transaccionActiva = TransactionSynchronizationManager.isActualTransactionActive();
        if (token == null || token.isBlank()) {
            return false;
        }
        return aceptar;
    }

    public synchronized void limpiar() {
        llamadas.clear();
        ultimaIp = null;
        aceptar = true;
        transaccionActiva = null;
    }

    public synchronized void rechazar() {
        aceptar = false;
    }

    public synchronized List<String> llamadas() {
        return new ArrayList<>(llamadas);
    }

    public synchronized String ultimaIp() {
        return ultimaIp;
    }

    public synchronized boolean transaccionActivaEnUltimaLlamada() {
        return Boolean.TRUE.equals(transaccionActiva);
    }

    public synchronized int totalLlamadas() {
        return llamadas.size();
    }
}
