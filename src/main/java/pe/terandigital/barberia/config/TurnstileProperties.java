package pe.terandigital.barberia.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuración de Cloudflare Turnstile para la reserva pública. Con {@code habilitado=false}
 * no se exige token ni se llama al verificador. Con {@code habilitado=true} se exige
 * {@code TURNSTILE_SECRET_KEY} al arrancar (fail-fast); la verificación es fail-closed.
 */
@ConfigurationProperties(prefix = "app.publico.turnstile")
public record TurnstileProperties(boolean habilitado, String secretKey, String verifyUrl) {

    public static final String DEFAULT_VERIFY_URL =
            "https://challenges.cloudflare.com/turnstile/v0/siteverify";

    public TurnstileProperties {
        secretKey = secretKey == null ? "" : secretKey.trim();
        verifyUrl = verifyUrl == null || verifyUrl.isBlank() ? DEFAULT_VERIFY_URL : verifyUrl.trim();
        if (habilitado && secretKey.isEmpty()) {
            throw new IllegalStateException(
                    "Turnstile está habilitado (TURNSTILE_ENABLED=true) pero falta TURNSTILE_SECRET_KEY");
        }
    }

    public boolean activo() {
        return habilitado;
    }
}
