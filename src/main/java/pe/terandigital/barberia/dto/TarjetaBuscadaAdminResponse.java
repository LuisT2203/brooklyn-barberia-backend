package pe.terandigital.barberia.dto;

/** Ficha resumida de la tarjeta encontrada por el dueño (incluye teléfono, token y código). */
public record TarjetaBuscadaAdminResponse(
        Long clienteId,
        String nombre,
        String telefono,
        boolean bloqueado,
        String tarjetaToken,
        String tarjetaCodigo,
        int sellosActuales,
        int sellosRequeridos,
        String premio,
        boolean premioListo,
        boolean programaActivo) {
}
