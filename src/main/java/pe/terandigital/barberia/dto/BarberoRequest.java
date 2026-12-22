package pe.terandigital.barberia.dto;

import java.util.List;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import pe.terandigital.barberia.model.Servicio;
/**
 * Cuerpo para crear o reemplazar un barbero.
 * {@code serviciosIds} nulo al crear significa "sin servicios"; al actualizar, "no cambiar vínculos".
 */
public record BarberoRequest(
        @NotBlank(message = "El nombre es obligatorio")
        @Size(max = 120, message = "El nombre no puede superar los 120 caracteres")
        String nombre,

        @Size(max = 255, message = "La URL de la foto no puede superar los 255 caracteres")
        String fotoUrl,

        @NotNull(message = "Indica si el barbero está activo")
        Boolean activo,

        @NotNull(message = "El orden es obligatorio")
        @Min(value = 0, message = "El orden no puede ser negativo")
        @Max(value = 9999, message = "El orden máximo es 9999")
        Integer orden,

        List<@NotNull(message = "Servicio inválido") Long> serviciosIds) {

    public BarberoRequest {
        nombre = nombre == null ? null : nombre.trim();
        if (fotoUrl != null) {
            String limpio = fotoUrl.trim();
            fotoUrl = limpio.isEmpty() ? null : limpio;
        }
        serviciosIds = serviciosIds == null
                ? null
                : serviciosIds.stream().distinct().toList();
    }
}
