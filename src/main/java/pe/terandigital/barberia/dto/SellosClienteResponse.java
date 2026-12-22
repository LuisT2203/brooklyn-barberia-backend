package pe.terandigital.barberia.dto;

import java.util.List;

/** Resumen de la tarjeta del cliente e historial de eventos (más recientes primero). */
public record SellosClienteResponse(
        Long clienteId,
        int sellosActuales,
        int sellosRequeridos,
        String premio,
        boolean premioListo,
        boolean programaActivo,
        List<EventoSelloDto> eventos) {
}
