package pe.terandigital.barberia.exception;

/** Conflicto de negocio (409) con un código legible para la UI. */
public class ConflictoConCodigoException extends RuntimeException {

    private final String codigo;

    public ConflictoConCodigoException(String codigo, String mensaje) {
        super(mensaje);
        this.codigo = codigo;
    }

    public String getCodigo() {
        return codigo;
    }
}
