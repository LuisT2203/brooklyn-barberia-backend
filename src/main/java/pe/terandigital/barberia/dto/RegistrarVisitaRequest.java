package pe.terandigital.barberia.dto;


import pe.terandigital.barberia.model.Servicio;
/**
 * Registro de visita sin cita desde el panel del dueño (CU-18). Servicio y barbero son contexto
 * opcional; {@code claveIdempotencia} es obligatoria y evita duplicar por doble toque/reintento.
 */
public record RegistrarVisitaRequest(
        Long servicioId,
        Long barberoId,
        String claveIdempotencia) {
}
