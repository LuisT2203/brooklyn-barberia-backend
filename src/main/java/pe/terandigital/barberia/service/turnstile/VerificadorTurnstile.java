package pe.terandigital.barberia.service.turnstile;

/**
 * Verificador server-side de tokens de Cloudflare Turnstile. Las implementaciones devuelven
 * {@code false} ante token inválido, error de red/HTTP o respuesta inválida (fail-closed) y
 * nunca deben exponer ni registrar el token ni el secreto.
 */
public interface VerificadorTurnstile {

    boolean verificar(String token, String ip);
}
