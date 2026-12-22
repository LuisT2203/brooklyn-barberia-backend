package pe.terandigital.barberia.validation;

import java.util.regex.Pattern;

import pe.terandigital.barberia.exception.SolicitudInvalidaException;

/**
 * Normaliza y valida celulares peruanos para la identidad del cliente (RN-01).
 * Acepta {@code 9XXXXXXXX}, {@code +519XXXXXXXX} y {@code 519XXXXXXXX}, con espacios, guiones,
 * puntos o paréntesis. Guarda siempre {@code +51XXXXXXXXX}. Solo se aceptan celulares de
 * 9 dígitos que empiezan con 9 (no fijos). Cualquier otro formato responde 400.
 */
public final class TelefonoPeru {

    public static final String MENSAJE_INVALIDO =
            "El teléfono debe ser un celular peruano válido de 9 dígitos que empiece con 9 (por ejemplo 912 345 678)";

    private static final Pattern CELULAR = Pattern.compile("^9\\d{8}$");

    private TelefonoPeru() {
    }

    public static String normalizar(String entrada) {
        if (entrada == null) {
            throw new SolicitudInvalidaException(MENSAJE_INVALIDO);
        }
        String limpio = entrada.replaceAll("[\\s\\-().]", "");
        String numero;
        if (limpio.startsWith("+51")) {
            numero = limpio.substring(3);
        } else if (limpio.startsWith("51") && limpio.length() == 11) {
            numero = limpio.substring(2);
        } else {
            numero = limpio;
        }
        if (!CELULAR.matcher(numero).matches()) {
            throw new SolicitudInvalidaException(MENSAJE_INVALIDO);
        }
        return "+51" + numero;
    }

    /** Últimos 9 dígitos (sin +51) para búsquedas y enlaces wa.me. */
    public static String soloNueveDigitos(String telefonoE164) {
        if (telefonoE164 == null) {
            return "";
        }
        String digitos = telefonoE164.replaceAll("\\D", "");
        return digitos.length() > 9 ? digitos.substring(digitos.length() - 9) : digitos;
    }
}
