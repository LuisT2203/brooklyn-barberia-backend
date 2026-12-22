package pe.terandigital.barberia.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Alta de cliente desde el panel: nombre y teléfono (celular peruano). {@code aceptaDatos} es
 * opcional y compatible con las llamadas existentes; el alta exprés del escáner lo envía en
 * {@code true} para registrar el consentimiento (Ley 29733) en {@code acepta_datos_en}.
 */
public record ClienteRequest(
        @NotBlank(message = "El nombre es obligatorio")
        @Size(max = 120, message = "El nombre no puede superar 120 caracteres")
        String nombre,

        @NotBlank(message = "El teléfono es obligatorio")
        @Size(max = 30, message = "El teléfono no es válido")
        String telefono,

        Boolean aceptaDatos) {
}
