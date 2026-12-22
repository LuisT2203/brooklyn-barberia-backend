package pe.terandigital.barberia.dto;

import java.time.LocalDateTime;

import jakarta.validation.constraints.NotNull;

/** Reprogramación de una cita existente (solo PENDIENTE o CONFIRMADA). */
public record ReprogramarCitaRequest(
        @NotNull(message = "La fecha y hora de inicio son obligatorias") LocalDateTime inicio,
        Boolean forzarCruce) {

    public boolean fuerzaCruce() {
        return Boolean.TRUE.equals(forzarCruce);
    }
}
