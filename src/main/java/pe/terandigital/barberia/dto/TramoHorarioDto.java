package pe.terandigital.barberia.dto;

import java.time.LocalTime;

import com.fasterxml.jackson.annotation.JsonFormat;

import pe.terandigital.barberia.model.HorarioBarbero;
import pe.terandigital.barberia.model.HorarioNegocio;
/** Tramo de horario semanal tal como lo expone la API ({@code HH:mm}). */
public record TramoHorarioDto(
        int diaSemana,
        @JsonFormat(pattern = "HH:mm") LocalTime horaInicio,
        @JsonFormat(pattern = "HH:mm") LocalTime horaFin) {

    public static TramoHorarioDto desde(HorarioNegocio horario) {
        return new TramoHorarioDto(horario.getDiaSemana(), horario.getHoraInicio(), horario.getHoraFin());
    }

    public static TramoHorarioDto desde(HorarioBarbero horario) {
        return new TramoHorarioDto(horario.getDiaSemana(), horario.getHoraInicio(), horario.getHoraFin());
    }
}
