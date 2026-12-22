package pe.terandigital.barberia.exception;

/** Límite de uso alcanzado (se responde 429 con Retry-After). */
public class DemasiadasSolicitudesException extends RuntimeException {

    private final long segundosRestantes;

    public DemasiadasSolicitudesException(String mensaje, long segundosRestantes) {
        super(mensaje);
        this.segundosRestantes = Math.max(1, segundosRestantes);
    }

    public long getSegundosRestantes() {
        return segundosRestantes;
    }
}
