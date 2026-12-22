package pe.terandigital.barberia.exception;

/** Recurso inexistente o de otro negocio (se responde 404 sin revelar cuál de las dos cosas). */
public class RecursoNoEncontradoException extends RuntimeException {

    public RecursoNoEncontradoException(String mensaje) {
        super(mensaje);
    }
}
