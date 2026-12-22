package pe.terandigital.barberia.util;

import java.util.Locale;
import java.util.Set;

/**
 * Nombre corto y seguro para la tarjeta pública: primer nombre + inicial del primer apellido
 * ("María García López" → "María G."; "Juan P." → "Juan P."; "Ana" → "Ana"), ignorando
 * partículas como "de", "la", "del", "los". Nunca expone el nombre completo ni el teléfono.
 */
public final class NombreCorto {

    private static final Set<String> PARTICULAS =
            Set.of("de", "del", "la", "las", "los", "y", "da", "do", "dos", "das", "e");

    private NombreCorto() {
    }

    public static String abreviar(String nombre) {
        if (nombre == null) {
            return "";
        }
        String limpio = nombre.trim().replaceAll("\\s+", " ");
        if (limpio.isEmpty()) {
            return "";
        }
        String[] partes = limpio.split(" ");
        String primero = capitalizar(partes[0]);
        if (partes.length == 1) {
            return primero;
        }
        String apellido = null;
        for (int i = 1; i < partes.length; i++) {
            String token = partes[i].replace(".", "").trim();
            if (token.isEmpty()) {
                continue;
            }
            if (PARTICULAS.contains(token.toLowerCase(Locale.ROOT))) {
                continue;
            }
            apellido = token;
            break;
        }
        if (apellido == null) {
            return primero;
        }
        return primero + " " + apellido.substring(0, 1).toUpperCase(Locale.ROOT) + ".";
    }

    private static String capitalizar(String texto) {
        if (texto.isEmpty()) {
            return texto;
        }
        return texto.substring(0, 1).toUpperCase(Locale.ROOT) + texto.substring(1);
    }
}
