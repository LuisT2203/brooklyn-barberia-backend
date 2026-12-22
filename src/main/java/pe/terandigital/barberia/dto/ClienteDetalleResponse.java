package pe.terandigital.barberia.dto;

import java.time.LocalDateTime;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonFormat;

/**
 * Ficha completa del cliente con su historial de citas (orden descendente por inicio) y el
 * resumen de su tarjeta de fidelidad (token/código para que el dueño comparta el link, saldo,
 * sellos requeridos, premio y si el programa está activo). No rompe los campos previos.
 */
public record ClienteDetalleResponse(
        Long id,
        String nombre,
        String telefono,
        String notas,
        boolean bloqueado,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm") LocalDateTime bloqueadoEn,
        int noShowTotal,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm") LocalDateTime ultimoNoShowEn,
        long citasCount,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm") LocalDateTime creadoEn,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm") LocalDateTime actualizadoEn,
        List<CitaDto> citas,
        String tarjetaToken,
        String tarjetaCodigo,
        String tarjetaNombre,
        String premio,
        int sellosActuales,
        int sellosRequeridos,
        boolean premioListo,
        boolean programaActivo) {
}
