package pe.terandigital.barberia.exception;

/**
 * Fallo de la verificación humana (Cloudflare Turnstile) en la reserva pública. El
 * {@link GlobalExceptionHandler} la traduce a 400 con código {@code VERIFICACION_HUMANA_FALLIDA}.
 */
public class VerificacionHumanaException extends RuntimeException {

    public static final String CODIGO = "VERIFICACION_HUMANA_FALLIDA";
    public static final String MENSAJE =
            "No pudimos verificar que eres una persona. Actualiza la página e inténtalo de nuevo.";

    public VerificacionHumanaException() {
        super(MENSAJE);
    }
}
