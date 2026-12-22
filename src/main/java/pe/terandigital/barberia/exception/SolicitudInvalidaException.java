package pe.terandigital.barberia.exception;

/** Petición sintácticamente válida pero con referencias inválidas para el negocio. Se responde 400. */
public class SolicitudInvalidaException extends RuntimeException {

    public SolicitudInvalidaException(String mensaje) {
        super(mensaje);
    }
}
