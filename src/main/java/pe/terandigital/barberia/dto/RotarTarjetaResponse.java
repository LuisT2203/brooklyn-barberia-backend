package pe.terandigital.barberia.dto;

/** Nuevas credenciales de la tarjeta tras rotar el acceso: invalida el link y código anteriores. */
public record RotarTarjetaResponse(
        String tarjetaToken,
        String tarjetaCodigo) {
}
