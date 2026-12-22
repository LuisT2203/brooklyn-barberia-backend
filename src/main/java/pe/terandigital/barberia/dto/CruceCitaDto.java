package pe.terandigital.barberia.dto;

import java.time.LocalDateTime;

import com.fasterxml.jackson.annotation.JsonFormat;

import pe.terandigital.barberia.model.Cita;
/** Cita activa con la que choca una creación o reprogramación manual. */
public record CruceCitaDto(
        Long citaId,
        String clienteNombre,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm") LocalDateTime inicio,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm") LocalDateTime fin) {
}
