package pe.terandigital.barberia.dto;

import java.time.LocalDateTime;

import com.fasterxml.jackson.annotation.JsonFormat;

import pe.terandigital.barberia.model.EstadoCita;

/**
 * Datos de "Mi tarjeta" pública (por token, sin sesión): solo lo necesario para pintar la
 * tarjeta y la próxima cita. Nunca incluye teléfono del cliente, IDs internos, email ni datos
 * de otros clientes. El teléfono del negocio es el contacto público ya visible en la landing.
 */
public record TarjetaPublicaResponse(
        NegocioMarcaDto negocio,
        String tarjetaNombre,
        String clienteNombre,
        String tarjetaCodigo,
        int sellosActuales,
        int sellosRequeridos,
        String premio,
        boolean premioListo,
        boolean programaActivo,
        ProximaCitaDto proximaCita) {

    public record NegocioMarcaDto(
            String slug,
            String nombre,
            String logoUrl,
            String colorMarca,
            String telefono) {
    }

    public record ProximaCitaDto(
            @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm") LocalDateTime inicio,
            @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm") LocalDateTime fin,
            String servicioNombre,
            String barberoNombre,
            String gestionToken,
            EstadoCita estado) {
    }
}
