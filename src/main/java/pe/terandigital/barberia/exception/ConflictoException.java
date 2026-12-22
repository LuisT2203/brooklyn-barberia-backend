package pe.terandigital.barberia.exception;

/** Conflicto con datos existentes (por ejemplo, un nombre o correo duplicado). Se responde 409. */
public class ConflictoException extends RuntimeException {

    public ConflictoException(String mensaje) {
        super(mensaje);
    }
}
