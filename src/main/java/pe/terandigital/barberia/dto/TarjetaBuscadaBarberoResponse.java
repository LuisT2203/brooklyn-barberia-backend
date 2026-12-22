package pe.terandigital.barberia.dto;

/**
 * Ficha acotada de la tarjeta para el barbero: solo lo necesario para registrar una visita.
 * Sin teléfono, notas, token, código, historial ni IDs internos de más.
 */
public record TarjetaBuscadaBarberoResponse(
        Long clienteId,
        String nombre,
        int sellosActuales,
        int sellosRequeridos,
        String premio,
        boolean premioListo,
        boolean programaActivo) {
}
