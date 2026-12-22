package pe.terandigital.barberia.dto;

/**
 * Resultado de una operación que crea un evento de sello (visita, ajuste o canje): evento,
 * saldo resultante, premio y actor que lo registró. En un reintento idempotente de una visita
 * ({@code replay = true}) devuelve el evento existente con el saldo actual sin duplicarlo.
 */
public record SelloOperacionResponse(
        Long eventoId,
        String tipo,
        int delta,
        int sellosActuales,
        int sellosRequeridos,
        String premio,
        boolean premioListo,
        boolean programaActivo,
        ActorSelloDto registradoPor,
        boolean replay) {
}
