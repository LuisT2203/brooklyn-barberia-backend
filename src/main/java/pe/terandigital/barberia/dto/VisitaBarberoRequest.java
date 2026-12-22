package pe.terandigital.barberia.dto;

/**
 * Registro de visita desde el acceso del barbero: el barbero sale de la sesión (nunca del body)
 * y el servicio es contexto opcional. {@code claveIdempotencia} es obligatoria.
 */
public record VisitaBarberoRequest(
        Long servicioId,
        String claveIdempotencia) {
}
