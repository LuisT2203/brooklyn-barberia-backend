package pe.terandigital.barberia.exception;

public class NoAutenticadoException extends RuntimeException {

    public NoAutenticadoException() {
        super("No autenticado");
    }
}
