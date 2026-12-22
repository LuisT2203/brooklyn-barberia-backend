package pe.terandigital.barberia.dto;

import jakarta.validation.constraints.Size;

/** Cancelación de una cita; el motivo es opcional (máximo 200 caracteres). */
public record CancelarCitaRequest(
        @Size(max = 200, message = "El motivo de cancelación no puede superar 200 caracteres") String motivo) {
}
