package pe.terandigital.barberia.dto;

import java.time.LocalDateTime;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Cuerpo de POST /api/admin/bloqueos. {@code barberoId} null = todo el negocio.
 * {@code inicio} y {@code fin} viajan como fecha-hora local del negocio, sin offset
 * (por ejemplo "2026-12-24T10:00"); el servicio los convierte a UTC usando la zona del negocio.
 */
public record BloqueoRequest(
        Long barberoId,

        @NotNull(message = "La fecha y hora de inicio es obligatoria")
        LocalDateTime inicio,

        @NotNull(message = "La fecha y hora de fin es obligatoria")
        LocalDateTime fin,

        @NotBlank(message = "El motivo es obligatorio")
        @Size(max = 200, message = "El motivo no puede superar los 200 caracteres")
        String motivo) {

    public BloqueoRequest {
        motivo = motivo == null ? null : motivo.trim();
    }
}
