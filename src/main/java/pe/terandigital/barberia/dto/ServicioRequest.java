package pe.terandigital.barberia.dto;

import java.math.BigDecimal;
import java.util.List;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import pe.terandigital.barberia.model.Barbero;
/**
 * Cuerpo para crear o reemplazar un servicio del negocio.
 * {@code barberosIds} nulo al crear significa "sin barberos"; al actualizar, "no cambiar vínculos".
 */
public record ServicioRequest(
        @NotBlank(message = "El nombre es obligatorio")
        @Size(max = 120, message = "El nombre no puede superar los 120 caracteres")
        String nombre,

        @Size(max = 500, message = "La descripción no puede superar los 500 caracteres")
        String descripcion,

        @NotNull(message = "El precio es obligatorio")
        @DecimalMin(value = "0.00", message = "El precio no puede ser negativo")
        @Digits(integer = 8, fraction = 2, message = "El precio admite hasta 8 enteros y 2 decimales")
        BigDecimal precio,

        @NotNull(message = "La duración es obligatoria")
        @Min(value = 5, message = "La duración mínima es de 5 minutos")
        @Max(value = 240, message = "La duración máxima es de 240 minutos")
        Integer duracionMin,

        @Size(max = 60, message = "La categoría no puede superar los 60 caracteres")
        String categoria,

        @Size(max = 255, message = "La URL de imagen no puede superar los 255 caracteres")
        String imagenUrl,

        @NotNull(message = "Indica si el servicio está activo")
        Boolean activo,

        @NotNull(message = "El orden es obligatorio")
        @Min(value = 0, message = "El orden no puede ser negativo")
        @Max(value = 9999, message = "El orden máximo es 9999")
        Integer orden,

        List<@NotNull(message = "Barbero inválido") Long> barberosIds) {

    public ServicioRequest {
        nombre = nombre == null ? null : nombre.trim();
        descripcion = opcional(descripcion);
        categoria = opcional(categoria);
        imagenUrl = opcional(imagenUrl);
        barberosIds = barberosIds == null
                ? null
                : barberosIds.stream().distinct().toList();
    }

    private static String opcional(String valor) {
        if (valor == null) {
            return null;
        }
        String limpio = valor.trim();
        return limpio.isEmpty() ? null : limpio;
    }
}
