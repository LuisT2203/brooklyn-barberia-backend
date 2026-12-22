package pe.terandigital.barberia.dto;

/**
 * Respuesta de "Quiero mi tarjeta": 201 con {@code tarjetaToken} solo si el cliente se creó en
 * esta solicitud; 200 con {@code tarjetaToken = null} y mensaje genérico si el teléfono ya
 * existe o está bloqueado (nunca revela la tarjeta ajena).
 */
public record QuieroMiTarjetaResponse(
        String tarjetaToken,
        String mensaje) {
}
