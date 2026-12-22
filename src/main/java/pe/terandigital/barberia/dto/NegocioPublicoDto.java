package pe.terandigital.barberia.dto;

/** Datos públicos mínimos del negocio para las respuestas de reserva y gestión. */
public record NegocioPublicoDto(
        String slug,
        String nombre,
        String direccion,
        String telefono) {
}
