package pe.terandigital.barberia.dto;

import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Respuesta de error uniforme de la API: siempre incluye {@code mensaje}.
 * {@code errores} solo aparece en errores de validación (campo -> detalle) y {@code codigo}
 * solo en errores de negocio que la UI necesita distinguir (p. ej. {@code HORARIO_NO_DISPONIBLE}).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiError(String mensaje, Map<String, String> errores, String codigo) {

    public ApiError(String mensaje) {
        this(mensaje, null, null);
    }

    public ApiError(String mensaje, Map<String, String> errores) {
        this(mensaje, errores, null);
    }

    public ApiError(String mensaje, String codigo) {
        this(mensaje, null, codigo);
    }
}
