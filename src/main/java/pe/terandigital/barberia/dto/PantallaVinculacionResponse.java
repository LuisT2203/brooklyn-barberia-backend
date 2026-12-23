package pe.terandigital.barberia.dto;

import java.time.Instant;

/**
 * Respuesta al pedido de vinculacion iniciado por la TV. El codigo de 6 digitos se muestra en la
 * pantalla de la TV y se valida desde el panel; {@code solicitudToken} queda solo en la TV y se
 * convierte en el token del enlace cuando el dueno aprueba.
 */
public record PantallaVinculacionResponse(String codigo, String solicitudToken, Instant expiraEn) {
}
