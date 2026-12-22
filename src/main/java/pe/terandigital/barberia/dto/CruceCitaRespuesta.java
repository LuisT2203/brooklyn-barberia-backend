package pe.terandigital.barberia.dto;

import java.util.List;

/** Cuerpo del 409 cuando la cita manual se cruza con otra cita activa del barbero. */
public record CruceCitaRespuesta(String mensaje, String codigo, List<CruceCitaDto> cruces) {
}
