package pe.terandigital.barberia.dto;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Locale;

/**
 * Generación de credenciales de tarjeta: token de 32 bytes en base64url sin padding (43 chars)
 * y código corto de 6 caracteres de un alfabeto sin ambiguos (sin 0/O/1/I/L). Nunca se derivan
 * del teléfono ni del ID del cliente.
 */
public final class TarjetaCredenciales {

    /** Alfabeto de 31 caracteres sin 0, O, 1, I ni L. */
    public static final String ALFABETO_CODIGO = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    public static final int LONGITUD_TOKEN = 43;
    public static final int LONGITUD_CODIGO = 6;

    private static final SecureRandom RANDOM = new SecureRandom();

    private TarjetaCredenciales() {
    }

    /** 32 bytes aleatorios en base64url sin padding: 43 caracteres [A-Za-z0-9_-]. */
    public static String generarToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** Código corto de 6 caracteres del alfabeto sin ambiguos. */
    public static String generarCodigo() {
        StringBuilder sb = new StringBuilder(LONGITUD_CODIGO);
        for (int i = 0; i < LONGITUD_CODIGO; i++) {
            sb.append(ALFABETO_CODIGO.charAt(RANDOM.nextInt(ALFABETO_CODIGO.length())));
        }
        return sb.toString();
    }

    /** Normaliza un código corto tecleado por el staff: trim + mayúsculas. */
    public static String normalizarCodigo(String codigo) {
        if (codigo == null) {
            return null;
        }
        String limpio = codigo.trim().toUpperCase(Locale.ROOT);
        return limpio.isEmpty() ? null : limpio;
    }

    public static boolean tokenTieneFormatoValido(String token) {
        return token != null && token.matches("^[A-Za-z0-9_-]{43}$");
    }
}
