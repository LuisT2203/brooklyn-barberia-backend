package pe.terandigital.barberia.dto;

import java.util.List;

/** Horario semanal (del negocio o de un barbero) ordenado por día y hora de inicio. */
public record HorariosResponse(List<TramoHorarioDto> tramos) {
}
