package pe.terandigital.barberia.dto;

import java.time.LocalDateTime;

import jakarta.validation.constraints.NotNull;

/**
 * Alta manual de una cita por el dueño. {@code inicio} viaja como fecha-hora local del negocio
 * sin offset (p. ej. "2026-12-21T16:00"). {@code forzarCruce} solo aplica cuando la cita se cruza
 * con citas CONFIRMADA marcadas "aún no llega".
 */
public record CrearCitaRequest(
        @NotNull(message = "El servicio es obligatorio") Long servicioId,
        @NotNull(message = "El barbero es obligatorio") Long barberoId,
        @NotNull(message = "El cliente es obligatorio") Long clienteId,
        @NotNull(message = "La fecha y hora de inicio son obligatorias") LocalDateTime inicio,
        Boolean forzarCruce) {

    public boolean fuerzaCruce() {
        return Boolean.TRUE.equals(forzarCruce);
    }
}
