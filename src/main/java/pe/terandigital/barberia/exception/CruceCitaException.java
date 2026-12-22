package pe.terandigital.barberia.exception;

import java.util.List;

import pe.terandigital.barberia.dto.CruceCitaDto;
/**
 * Conflicto de solape controlado (409) con código legible por la UI:
 * {@code CRUCE_AUN_NO_LLEGA} (se puede forzar con {@code forzarCruce=true}) o
 * {@code CRUCE_NO_PERMITIDO} (alguna cita cruzada no tiene aviso "aún no llega").
 */
public class CruceCitaException extends RuntimeException {

    public static final String AUN_NO_LLEGA = "CRUCE_AUN_NO_LLEGA";
    public static final String NO_PERMITIDO = "CRUCE_NO_PERMITIDO";

    private final String codigo;
    private final List<CruceCitaDto> cruces;

    public CruceCitaException(String codigo, String mensaje, List<CruceCitaDto> cruces) {
        super(mensaje);
        this.codigo = codigo;
        this.cruces = List.copyOf(cruces);
    }

    public String getCodigo() {
        return codigo;
    }

    public List<CruceCitaDto> getCruces() {
        return cruces;
    }
}
