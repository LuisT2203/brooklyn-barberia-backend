package pe.terandigital.barberia.dto;

import java.math.BigDecimal;
import java.util.List;

import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.model.Servicio;

/**
 * Catálogo público de un negocio: solo datos visibles para el cliente (nunca campos internos
 * como id del negocio, activo, negocioId, timestamps, correos ni contraseñas). Incluye los
 * ajustes públicos de agenda necesarios para el wizard (si la agenda está activa, antelación,
 * horizonte, granularidad y el horario semanal del negocio).
 */
public record CatalogoPublicoResponse(
        NegocioCatalogoDto negocio,
        List<ServicioCatalogoDto> servicios,
        List<BarberoCatalogoDto> barberos,
        FidelidadCatalogoDto fidelidad) {

    /** Configuración pública de la tarjeta de fidelidad (sin sellos internos ni clientes). */
    public record FidelidadCatalogoDto(
            boolean activa,
            String nombre,
            int sellosRequeridos,
            String premio) {
    }

    public record NegocioCatalogoDto(
            String slug,
            String nombre,
            String direccion,
            String telefono,
            String emailContacto,
            String instagramUrl,
            String logoUrl,
            String colorMarca,
            String moneda,
            String zonaHoraria,
            boolean agendaPublicaActiva,
            int antelacionMinimaMin,
            int horizonteDias,
            int granularidadMin,
            List<TramoHorarioPublicoDto> horario) {

        public static NegocioCatalogoDto desde(Negocio negocio, List<TramoHorarioPublicoDto> horario) {
            return new NegocioCatalogoDto(
                    negocio.getSlug(),
                    negocio.getNombre(),
                    negocio.getDireccion(),
                    negocio.getTelefono(),
                    negocio.getEmailContacto(),
                    negocio.getInstagramUrl(),
                    negocio.getLogoUrl(),
                    negocio.getColorMarca(),
                    negocio.getMoneda(),
                    negocio.getZonaHoraria(),
                    negocio.isAgendaPublicaActiva(),
                    negocio.getAntelacionMinimaMin(),
                    negocio.getHorizonteDias(),
                    negocio.getGranularidadMin(),
                    horario == null ? List.of() : List.copyOf(horario));
        }
    }

    /** Tramo semanal del horario del negocio: diaSemana ISO 1 (lunes) a 7 (domingo). */
    public record TramoHorarioPublicoDto(
            int diaSemana,
            String horaInicio,
            String horaFin) {
    }

    public record ServicioCatalogoDto(
            Long id,
            String nombre,
            String descripcion,
            BigDecimal precio,
            Integer duracionMin,
            String categoria,
            String imagenUrl,
            int orden,
            List<Long> barberosIds) {
    }

    public record BarberoCatalogoDto(
            Long id,
            String nombre,
            String fotoUrl,
            int orden,
            List<Long> serviciosIds) {
    }
}
