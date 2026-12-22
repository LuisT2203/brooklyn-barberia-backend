package pe.terandigital.barberia.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Configuración de la tarjeta de fidelidad que edita el dueño (RF-FI-01/05, CU-17). */
public record FidelidadConfigRequest(
        @NotBlank(message = "El nombre de la tarjeta es obligatorio")
        @Size(max = 120, message = "El nombre de la tarjeta no puede superar 120 caracteres")
        String nombre,

        @NotNull(message = "Los sellos requeridos son obligatorios")
        @Min(value = 2, message = "Los sellos requeridos deben estar entre 2 y 20")
        @Max(value = 20, message = "Los sellos requeridos deben estar entre 2 y 20")
        Integer sellosRequeridos,

        @NotBlank(message = "El premio es obligatorio")
        @Size(max = 160, message = "El premio no puede superar 160 caracteres")
        String premio,

        @NotNull(message = "Indica si el programa está activo")
        Boolean activa) {
}
