package pe.terandigital.barberia.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import pe.terandigital.barberia.validation.GranularidadValida;
/**
 * Cuerpo de PUT /api/admin/agenda/configuracion: los 9 parámetros de agenda del negocio.
 * Los rangos se validan aquí y también con CHECK en la base; la granularidad solo admite
 * 15, 30 o 60 minutos.
 */
public record AgendaConfiguracionRequest(
        @NotNull(message = "Indica si la agenda pública está activa")
        Boolean agendaPublicaActiva,

        @NotNull(message = "La retención es obligatoria")
        @Min(value = 1, message = "La retención debe estar entre 1 y 120 minutos")
        @Max(value = 120, message = "La retención debe estar entre 1 y 120 minutos")
        Integer retencionMin,

        @NotNull(message = "La granularidad es obligatoria")
        @GranularidadValida
        Integer granularidadMin,

        @NotNull(message = "La antelación mínima es obligatoria")
        @Min(value = 0, message = "La antelación mínima debe estar entre 0 y 1440 minutos")
        @Max(value = 1440, message = "La antelación mínima debe estar entre 0 y 1440 minutos")
        Integer antelacionMinimaMin,

        @NotNull(message = "El horizonte es obligatorio")
        @Min(value = 1, message = "El horizonte debe estar entre 1 y 365 días")
        @Max(value = 365, message = "El horizonte debe estar entre 1 y 365 días")
        Integer horizonteDias,

        @NotNull(message = "La ventana de cancelación es obligatoria")
        @Min(value = 0, message = "La ventana de cancelación debe estar entre 0 y 10080 minutos")
        @Max(value = 10080, message = "La ventana de cancelación debe estar entre 0 y 10080 minutos")
        Integer ventanaCancelacionMin,

        @NotNull(message = "El máximo de citas activas por teléfono es obligatorio")
        @Min(value = 1, message = "El máximo de citas activas por teléfono debe estar entre 1 y 10")
        @Max(value = 10, message = "El máximo de citas activas por teléfono debe estar entre 1 y 10")
        Integer maxCitasActivasTelefono,

        @NotNull(message = "El umbral de no-shows es obligatorio")
        @Min(value = 1, message = "El umbral de no-shows debe estar entre 1 y 20")
        @Max(value = 20, message = "El umbral de no-shows debe estar entre 1 y 20")
        Integer umbralNoShows,

        @NotNull(message = "El cooldown de reseña es obligatorio")
        @Min(value = 0, message = "El cooldown de reseña debe estar entre 0 y 365 días")
        @Max(value = 365, message = "El cooldown de reseña debe estar entre 0 y 365 días")
        Integer resenaCooldownDias) {
}
