package pe.terandigital.barberia.dto;

import java.time.LocalDate;
import java.util.List;

/** Horas disponibles (HH:mm, hora local del negocio) para la reserva pública. */
public record DisponibilidadPublicaResponse(LocalDate fecha, List<String> horas) {
}
