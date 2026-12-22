package pe.terandigital.barberia.dto;

import java.time.LocalDateTime;

/**
 * Alta de una reserva pública (CU-01). {@code inicio} viaja como fecha-hora local del negocio
 * sin offset (p. ej. "2026-12-21T16:00"). La validación se hace en el servicio para que el
 * límite de uso cuente también las solicitudes inválidas.
 */
public record CrearReservaPublicaRequest(
        Long servicioId,
        Long barberoId,
        LocalDateTime inicio,
        String nombre,
        String telefono,
        Boolean aceptaDatos) {
}
