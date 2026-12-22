package pe.terandigital.barberia.dto;

/**
 * Token CSRF para el bootstrap del frontend. El mismo valor viaja en la cookie XSRF-TOKEN
 * y debe reenviarse en el header indicado (X-XSRF-TOKEN).
 */
public record CsrfResponse(String token, String headerName) {
}
