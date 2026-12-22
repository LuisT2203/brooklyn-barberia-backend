package pe.terandigital.barberia.dto;

import java.time.LocalDate;
import java.util.List;

/** Agenda diaria del barbero autenticado (solo sus citas, sin teléfonos de clientes). */
public record AgendaBarberoResponse(
        LocalDate fecha,
        String horaInicio,
        String horaFin,
        List<CitaDto> citas) {
}
