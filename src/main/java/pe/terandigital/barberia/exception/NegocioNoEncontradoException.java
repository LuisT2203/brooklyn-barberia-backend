package pe.terandigital.barberia.exception;


import pe.terandigital.barberia.model.Negocio;
public class NegocioNoEncontradoException extends RuntimeException {

    public NegocioNoEncontradoException() {
        super("Negocio no encontrado");
    }
}
