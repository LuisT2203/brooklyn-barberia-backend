package pe.terandigital.barberia.pantalla;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import pe.terandigital.barberia.exception.SolicitudInvalidaException;

import pe.terandigital.barberia.util.YouTubeUrl;
/**
 * Parser de URLs de YouTube: formatos aceptados (watch, youtu.be, shorts, embed, playlist,
 * music), canonicalización a VIDEO/PLAYLIST + id y rechazo de dominios/esquemas/ids inválidos.
 */
class YouTubeUrlTest {

    @Test
    void aceptaYCanonicalizaVideos() {
        assertVideo("https://www.youtube.com/watch?v=dQw4w9WgXcQ", "dQw4w9WgXcQ");
        assertVideo("http://youtube.com/watch?v=dQw4w9WgXcQ&t=42s", "dQw4w9WgXcQ");
        assertVideo("https://m.youtube.com/watch?v=abc_123-XYZ&list=PLotra", "abc_123-XYZ");
        assertVideo("  https://www.youtube.com/watch?v=dQw4w9WgXcQ  ", "dQw4w9WgXcQ");
        assertVideo("https://youtu.be/dQw4w9WgXcQ", "dQw4w9WgXcQ");
        assertVideo("https://youtu.be/dQw4w9WgXcQ?t=5&si=abc", "dQw4w9WgXcQ");
        assertVideo("https://www.youtu.be/id_Con-Guiones", "id_Con-Guiones");
        assertVideo("https://www.youtube.com/shorts/abcDEF_123-x", "abcDEF_123-x");
        assertVideo("https://www.youtube.com/shorts/abcDEF_123-x/", "abcDEF_123-x");
        assertVideo("https://www.youtube.com/embed/dQw4w9WgXcQ?autoplay=1", "dQw4w9WgXcQ");
        assertVideo("https://music.youtube.com/watch?v=music_Vid-1", "music_Vid-1");
        assertVideo("https://www.youtube.com/watch?v=abc%5F123", "abc_123");
    }

    @Test
    void aceptaYCanonicalizaPlaylists() {
        assertPlaylist("https://www.youtube.com/playlist?list=PLabc_123-XYZ", "PLabc_123-XYZ");
        assertPlaylist("http://youtube.com/playlist?list=PLabc123", "PLabc123");
        assertPlaylist("https://music.youtube.com/playlist?list=OLAK5uy_abc-123", "OLAK5uy_abc-123");
        assertPlaylist("https://www.youtube.com/playlist?list=PLabc123&si=xyz", "PLabc123");
        assertPlaylist("https://m.youtube.com/playlist?list=PLdesdeM", "PLdesdeM");
    }

    @Test
    void rechazaDominiosEsquemasYFormatosInvalidos() {
        for (String url : new String[] {
                null,
                "",
                "   ",
                "https://vimeo.com/123456",
                "https://youtube.com.evil.com/watch?v=abc123",
                "https://notyoutube.com/watch?v=abc123",
                "https://www.youtube.com.fake/watch?v=abc123",
                "javascript:alert(1)",
                "data:text/html,<script>alert(1)</script>",
                "ftp://youtube.com/watch?v=abc123",
                "file:///etc/passwd",
                "youtube.com/watch?v=abc123",
                "//youtube.com/watch?v=abc123",
                "https://youtube.com:8443/watch?v=abc123",
                "https://usuario@youtube.com/watch?v=abc123",
                "https://www.youtube.com/watch",
                "https://www.youtube.com/watch?v=",
                "https://www.youtube.com/watch?v=abc$def",
                "https://www.youtube.com/watch?v=abc/def",
                "https://www.youtube.com/watch?v=" + "a".repeat(65),
                "https://youtu.be/",
                "https://youtu.be/abc/def",
                "https://youtu.be/abc$def",
                "https://www.youtube.com/shorts/",
                "https://www.youtube.com/shorts/abc/extra",
                "https://www.youtube.com/embed/",
                "https://www.youtube.com/embed/abc/extra",
                "https://www.youtube.com/playlist",
                "https://www.youtube.com/playlist?list=",
                "https://www.youtube.com/playlist?list=PL con espacio",
                "https://www.youtube.com/channel/UC123",
                "https://www.youtube.com/watch?v=abc123&v=def456&x=" + "z".repeat(520),
                "no es una url"
        }) {
            assertThrows(SolicitudInvalidaException.class, () -> YouTubeUrl.parsear(url),
                    "debió rechazar: " + url);
        }
    }

    @Test
    void mensajesClarosYLimiteDeLargo() {
        SolicitudInvalidaException dominio = assertThrows(SolicitudInvalidaException.class,
                () -> YouTubeUrl.parsear("https://vimeo.com/123"));
        assertTrue(dominio.getMessage().contains("YouTube"));

        SolicitudInvalidaException esquema = assertThrows(SolicitudInvalidaException.class,
                () -> YouTubeUrl.parsear("javascript:alert(1)"));
        assertTrue(esquema.getMessage().contains("http"));

        SolicitudInvalidaException formato = assertThrows(SolicitudInvalidaException.class,
                () -> YouTubeUrl.parsear("https://www.youtube.com/watch"));
        assertTrue(formato.getMessage().contains("video") || formato.getMessage().contains("playlist"));

        SolicitudInvalidaException largo = assertThrows(SolicitudInvalidaException.class,
                () -> YouTubeUrl.parsear("https://youtu.be/abc?x=" + "a".repeat(500)));
        assertTrue(largo.getMessage().contains("500"));
    }

    private static void assertVideo(String url, String idEsperado) {
        YouTubeUrl.Resultado r = YouTubeUrl.parsear(url);
        assertEquals(YouTubeUrl.TIPO_VIDEO, r.tipo(), url);
        assertEquals(idEsperado, r.id(), url);
        assertEquals("https://www.youtube.com/watch?v=" + idEsperado, r.urlCanonica(), url);
    }

    private static void assertPlaylist(String url, String idEsperado) {
        YouTubeUrl.Resultado r = YouTubeUrl.parsear(url);
        assertEquals(YouTubeUrl.TIPO_PLAYLIST, r.tipo(), url);
        assertEquals(idEsperado, r.id(), url);
        assertEquals("https://www.youtube.com/playlist?list=" + idEsperado, r.urlCanonica(), url);
    }
}
