package pe.terandigital.barberia.dto;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/**
 * Cuerpo de PUT /api/admin/horarios/negocio y PUT /api/admin/barberos/{id}/horarios.
 * Reemplaza por completo los tramos del día: una lista vacía deja el horario cerrado siempre.
 */
public record HorariosRequest(
        @NotNull(message = "La lista de tramos es obligatoria")
        List<@Valid @NotNull(message = "Tramo inválido") TramoHorarioRequest> tramos) {
}
