package pe.terandigital.barberia.dto;

import java.time.LocalDate;
import java.util.List;

/** Agenda diaria del dueño: rango del negocio para la fecha, barberos y citas ordenadas. */
public record AgendaAdminResponse(
        LocalDate fecha,
        String horaInicio,
        String horaFin,
        List<BarberoAgendaDto> barberos,
        List<CitaDto> citas) {

    public record BarberoAgendaDto(Long id, String nombre) {
    }
}
