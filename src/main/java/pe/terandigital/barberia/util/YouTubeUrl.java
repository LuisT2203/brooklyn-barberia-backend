package pe.terandigital.barberia.util;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Pattern;

import pe.terandigital.barberia.exception.SolicitudInvalidaException;

/**
 * Parser de URLs de YouTube para la pantalla TV. Acepta:
 * <ul>
 *   <li>Video: {@code youtube.com/watch?v=ID}, {@code youtu.be/ID}, {@code youtube.com/shorts/ID},
 *       {@code youtube.com/embed/ID} y {@code music.youtube.com/watch?v=ID} (también m./www.).</li>
 *   <li>Playlist: {@code youtube.com/playlist?list=ID} y {@code music.youtube.com/playlist?list=ID}.</li>
 * </ul>
 * Normaliza a {@code VIDEO} o {@code PLAYLIST} + id y devuelve la URL canónica
 * ({@code https://www.youtube.com/watch?v=ID} o {@code https://www.youtube.com/playlist?list=ID}).
 * Solo se aceptan http/https de esos dominios (sin puerto ni userinfo); el id debe ser
 * {@code [A-Za-z0-9_-]{1,64}}. Cualquier otra cosa lanza 400 con un mensaje claro.
 */
public final class YouTubeUrl {

    public static final int MAX_URL = 500;
    public static final String TIPO_VIDEO = "VIDEO";
    public static final String TIPO_PLAYLIST = "PLAYLIST";

    private static final Pattern ID_VALIDO = Pattern.compile("^[A-Za-z0-9_-]{1,64}$");
    private static final Pattern SEGMENTO = Pattern.compile("^[A-Za-z0-9_-]+$");

    private YouTubeUrl() {
    }

    public record Resultado(String tipo, String id, String urlCanonica) {
    }

    public static Resultado parsear(String entrada) {
        String limpia = entrada == null ? "" : entrada.trim();
        if (limpia.isEmpty()) {
            throw new SolicitudInvalidaException("La URL de YouTube es obligatoria");
        }
        if (limpia.length() > MAX_URL) {
            throw new SolicitudInvalidaException(
                    "La URL de YouTube no puede superar " + MAX_URL + " caracteres");
        }
        URI uri;
        try {
            uri = new URI(limpia);
        } catch (URISyntaxException ex) {
            throw invalida("La URL de YouTube no es válida");
        }
        String esquema = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!"http".equals(esquema) && !"https".equals(esquema)) {
            throw invalida("La URL de YouTube debe empezar con http:// o https://");
        }
        if (uri.getRawUserInfo() != null || uri.getPort() != -1) {
            throw invalida("La URL de YouTube no es válida");
        }
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        boolean acortador = host.equals("youtu.be") || host.equals("www.youtu.be");
        boolean youtube = host.equals("youtube.com")
                || host.equals("www.youtube.com")
                || host.equals("m.youtube.com")
                || host.equals("music.youtube.com");
        if (!acortador && !youtube) {
            throw invalida("Solo se aceptan enlaces de YouTube (youtube.com, music.youtube.com o youtu.be)");
        }

        String path = normalizarPath(uri.getPath());
        if (acortador) {
            // youtu.be/ID (un único segmento después de la barra)
            String id = segmentoUnico(path, "/");
            if (id == null) {
                throw formatoNoReconocido();
            }
            return video(id);
        }

        if (path.equals("/watch")) {
            String id = queryParam(uri, "v");
            if (id == null || id.isEmpty()) {
                throw formatoNoReconocido();
            }
            return video(id);
        }
        if (path.equals("/playlist")) {
            String id = queryParam(uri, "list");
            if (id == null || id.isEmpty()) {
                throw formatoNoReconocido();
            }
            return playlist(id);
        }
        if (path.startsWith("/shorts/")) {
            String id = segmentoUnico(path.substring("/shorts".length()), "/");
            if (id == null) {
                throw formatoNoReconocido();
            }
            return video(id);
        }
        if (path.startsWith("/embed/")) {
            String id = segmentoUnico(path.substring("/embed".length()), "/");
            if (id == null) {
                throw formatoNoReconocido();
            }
            return video(id);
        }
        throw formatoNoReconocido();
    }

    private static Resultado video(String id) {
        validarId(id);
        return new Resultado(TIPO_VIDEO, id, "https://www.youtube.com/watch?v=" + id);
    }

    private static Resultado playlist(String id) {
        validarId(id);
        return new Resultado(TIPO_PLAYLIST, id, "https://www.youtube.com/playlist?list=" + id);
    }

    private static void validarId(String id) {
        if (id == null || !ID_VALIDO.matcher(id).matches()) {
            throw invalida("El identificador de YouTube no es válido");
        }
    }

    private static String normalizarPath(String path) {
        if (path == null || path.isEmpty()) {
            return "/";
        }
        String resultado = path;
        while (resultado.length() > 1 && resultado.endsWith("/")) {
            resultado = resultado.substring(0, resultado.length() - 1);
        }
        return resultado;
    }

    /** Devuelve el id si {@code resto} tiene exactamente la forma {@code /ID} (sin más barras). */
    private static String segmentoUnico(String resto, String prefijo) {
        if (resto == null || !resto.startsWith(prefijo)) {
            return null;
        }
        String id = resto.substring(prefijo.length());
        if (id.isEmpty() || id.contains("/") || !SEGMENTO.matcher(id).matches()) {
            return null;
        }
        return id;
    }

    private static String queryParam(URI uri, String nombre) {
        String raw = uri.getRawQuery();
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        for (String par : raw.split("&")) {
            int idx = par.indexOf('=');
            String clave = idx >= 0 ? par.substring(0, idx) : par;
            if (clave.equals(nombre)) {
                String valor = idx >= 0 ? par.substring(idx + 1) : "";
                try {
                    return URLDecoder.decode(valor, StandardCharsets.UTF_8);
                } catch (IllegalArgumentException ex) {
                    return null;
                }
            }
        }
        return null;
    }

    private static SolicitudInvalidaException formatoNoReconocido() {
        return invalida(
                "El enlace de YouTube debe ser un video (watch?v=, youtu.be/, shorts/ o embed/) "
                        + "o una playlist (playlist?list=...)");
    }

    private static SolicitudInvalidaException invalida(String mensaje) {
        return new SolicitudInvalidaException(mensaje);
    }
}
