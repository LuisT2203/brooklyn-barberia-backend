package pe.terandigital.barberia.dto;

/**
 * Búsqueda de tarjeta por el staff: exactamente uno de {@code codigo} (código corto, se
 * normaliza a mayúsculas) o {@code token} (extraído del QR). POST con body para no poner
 * tokens en query strings ni logs.
 */
public record BuscarTarjetaRequest(
        String codigo,
        String token) {
}
