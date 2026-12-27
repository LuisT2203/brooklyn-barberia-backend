package pe.terandigital.barberia.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;

import pe.terandigital.barberia.util.TiempoNegocio;

import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.model.EstadoCita;
import pe.terandigital.barberia.model.OrigenCita;
/**
 * Cita tal como la exponen la agenda del dueño y la del barbero. Las fechas y horas van en hora
 * local del negocio sin offset (p. ej. "2026-12-21T16:00"); {@code cliente.telefono} solo se
 * incluye en las respuestas del dueño (en la agenda del barbero se omite).
 * {@code telefonoVerificado} indica si el cliente ya verificó su teléfono por WhatsApp (las
 * citas manuales no lo exigen para confirmar).
 */
public record CitaDto(
        Long id,
        ClienteCitaDto cliente,
        Long barberoId,
        String barberoNombre,
        Long servicioId,
        String servicioNombre,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm") LocalDateTime inicio,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm") LocalDateTime fin,
        EstadoCita estado,
        OrigenCita origen,
        BigDecimal precio,
        int duracionMin,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm") LocalDateTime avisoNoLlegaEn,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm") LocalDateTime inicioAtencionEn,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm") LocalDateTime completadoEn,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm") LocalDateTime noShowEn,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm") LocalDateTime canceladaEn,
        String motivoCancelacion,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm") LocalDateTime retencionHasta,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm") LocalDateTime creadoEn,
        boolean telefonoVerificado) {

    /** Datos mínimos del cliente dentro de una cita; el teléfono solo viaja al dueño. */
    public record ClienteCitaDto(
            Long id,
            String nombre,
            @JsonInclude(JsonInclude.Include.NON_NULL) String telefono) {
    }

    public static CitaDto desde(Cita cita, ZoneId zona, boolean incluirTelefono) {
        return new CitaDto(
                cita.getId(),
                new ClienteCitaDto(
                        cita.getCliente().getId(),
                        cita.getCliente().getNombre(),
                        incluirTelefono ? cita.getCliente().getTelefonoE164() : null),
                cita.getBarbero().getId(),
                cita.getBarbero().getNombre(),
                cita.getServicio().getId(),
                cita.getServicioNombre(),
                TiempoNegocio.aLocal(cita.getInicio(), zona),
                TiempoNegocio.aLocal(cita.getFin(), zona),
                cita.getEstado(),
                cita.getOrigen(),
                cita.getPrecio(),
                cita.getDuracionMin(),
                aLocal(cita.getAvisoNoLlegaEn(), zona),
                aLocal(cita.getInicioAtencionEn(), zona),
                aLocal(cita.getCompletadoEn(), zona),
                aLocal(cita.getNoShowEn(), zona),
                aLocal(cita.getCanceladaEn(), zona),
                cita.getMotivoCancelacion(),
                aLocal(cita.getRetencionHasta(), zona),
                aLocal(cita.getCreadoEn(), zona),
                cita.getCliente().getTelefonoVerificadoEn() != null);
    }

    private static LocalDateTime aLocal(java.time.Instant instante, ZoneId zona) {
        return instante == null ? null : TiempoNegocio.aLocal(instante, zona);
    }
}
