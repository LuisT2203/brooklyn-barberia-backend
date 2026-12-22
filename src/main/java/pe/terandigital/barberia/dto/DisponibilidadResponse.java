package pe.terandigital.barberia.dto;

import java.time.LocalDate;
import java.util.List;

/** Horas disponibles (HH:mm, hora local del negocio) para una cita manual del dueño. */
public record DisponibilidadResponse(LocalDate fecha, List<String> horas) {
}
