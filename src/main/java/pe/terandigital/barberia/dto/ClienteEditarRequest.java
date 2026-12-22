package pe.terandigital.barberia.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Edición de la ficha de un cliente: nombre y notas internas. */
public record ClienteEditarRequest(
        @NotBlank(message = "El nombre es obligatorio")
        @Size(max = 120, message = "El nombre no puede superar 120 caracteres")
        String nombre,

        @Size(max = 2000, message = "Las notas no pueden superar 2000 caracteres")
        String notas) {
}
