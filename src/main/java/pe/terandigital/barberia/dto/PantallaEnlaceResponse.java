package pe.terandigital.barberia.dto;

/**
 * Respuesta de generar/rotar el enlace de la TV. {@code urlTv} es la ruta relativa
 * {@code /tv/{token}}; el token se muestra una única vez y no se guarda plano.
 */
public record PantallaEnlaceResponse(String urlTv) {
}
