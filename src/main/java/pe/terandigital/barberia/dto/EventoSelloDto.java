package pe.terandigital.barberia.dto;

import java.time.LocalDateTime;
import java.time.ZoneId;

import com.fasterxml.jackson.annotation.JsonFormat;

import pe.terandigital.barberia.util.TiempoNegocio;

import pe.terandigital.barberia.model.EventoSello;
/**
 * Evento del historial de sellos tal como lo ve el dueño: tipo, delta, motivo, fecha local,
 * contexto (cita/servicio/barbero si aplica) y el actor que lo registró (usuario, rol y correo)
 * o {@code null} para eventos del sistema/migración.
 */
public record EventoSelloDto(
        Long id,
        String tipo,
        int delta,
        String motivo,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm") LocalDateTime fecha,
        Long citaId,
        Long servicioId,
        String servicioNombre,
        Long barberoId,
        String barberoNombre,
        ActorSelloDto registradoPor) {

    public static EventoSelloDto desde(EventoSello evento, ZoneId zona) {
        return new EventoSelloDto(
                evento.getId(),
                evento.getTipo().name(),
                evento.getDelta(),
                evento.getMotivo(),
                TiempoNegocio.aLocal(evento.getCreadoEn(), zona),
                evento.getCita() == null ? null : evento.getCita().getId(),
                evento.getServicio() == null ? null : evento.getServicio().getId(),
                evento.getServicio() == null ? null : evento.getServicio().getNombre(),
                evento.getBarbero() == null ? null : evento.getBarbero().getId(),
                evento.getBarbero() == null ? null : evento.getBarbero().getNombre(),
                ActorSelloDto.desde(evento.getUsuario()));
    }
}
