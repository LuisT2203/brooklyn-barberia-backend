package pe.terandigital.barberia.dto;

import java.time.LocalDateTime;
import java.time.ZoneId;

import com.fasterxml.jackson.annotation.JsonFormat;

import pe.terandigital.barberia.model.Barbero;

import pe.terandigital.barberia.model.Bloqueo;
import pe.terandigital.barberia.util.TiempoNegocio;
/**
 * Bloqueo expuesto por la API: {@code inicio} y {@code fin} van como fecha-hora local del negocio
 * sin offset (por ejemplo "2026-12-24T10:00"). {@code barberoId} y {@code barberoNombre} son null
 * cuando el bloqueo aplica a todo el negocio.
 */
public record BloqueoResponse(
        Long id,
        Long barberoId,
        String barberoNombre,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm") LocalDateTime inicio,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm") LocalDateTime fin,
        String motivo) {

    public static BloqueoResponse desde(Bloqueo bloqueo, ZoneId zona) {
        Barbero barbero = bloqueo.getBarbero();
        return new BloqueoResponse(
                bloqueo.getId(),
                barbero == null ? null : barbero.getId(),
                barbero == null ? null : barbero.getNombre(),
                TiempoNegocio.aLocal(bloqueo.getInicio(), zona),
                TiempoNegocio.aLocal(bloqueo.getFin(), zona),
                bloqueo.getMotivo());
    }
}
