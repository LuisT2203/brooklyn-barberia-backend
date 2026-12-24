package pe.terandigital.barberia.dto;

import java.util.List;

/**
 * Datos públicos de la pantalla TV (solo lectura por token). Nunca incluye teléfonos, IDs de
 * cliente, correos ni notas: el cliente aparece solo con nombre corto y las citas se limitan a
 * las de hoy en CONFIRMADA o EN_ATENCION.
 */
public record PantallaPublicaResponse(
        NegocioDto negocio,
        String fecha,
        List<BarberoDto> barberos,
        List<CitaDto> citas,
        YouTubeDto youtube,
        boolean modoLigero) {

    public record NegocioDto(String slug, String nombre, String logoUrl, String colorMarca) {
    }

    public record BarberoDto(Long id, String nombre) {
    }

    public record CitaDto(
            String inicio,
            String fin,
            String servicioNombre,
            String clienteNombre,
            Long barberoId,
            String barberoNombre,
            String estado) {
    }

    public record YouTubeDto(String tipo, String id) {
    }
}
