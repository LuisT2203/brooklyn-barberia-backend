package pe.terandigital.barberia.pantalla;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.model.Auditoria;
import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte.SesionPrueba;
import pe.terandigital.barberia.soporte.BaseIntegracionTest;

import pe.terandigital.barberia.model.Pantalla;
/**
 * Pantalla TV del dueño (/api/admin/pantalla): GET crea la fila por defecto sin exponer token;
 * PUT valida YouTube (canonicalizado), activa y nombre, limpia con vacío/null y audita sin
 * tokens; POST /enlace genera un token de 43 chars que se muestra una sola vez, guarda solo su
 * SHA-256 en token_hash, rota (el anterior deja de servir) y audita sin token. Permisos y CSRF.
 */
@SpringBootTest
@AutoConfigureMockMvc
class PantallaAdminIntegracionTest extends BaseIntegracionTest {

    private static final String PANTALLA = "/api/admin/pantalla";

    @Autowired
    private MockMvc mockMvc;

    private record Base(Negocio negocio, SesionPrueba dueno, SesionPrueba leo) {
    }

    private Base preparar() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocio);
        Barbero leo = guardarBarbero(negocio, "Leo", true, 1);
        guardarUsuarioBarbero(negocio, leo, "leo@brooklyn.pe", "Barbero2026!", true);
        SesionPrueba dueno = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");
        SesionPrueba sesionLeo = ApiPruebaSoporte.iniciarSesion(mockMvc, "leo@brooklyn.pe", "Barbero2026!");
        return new Base(negocio, dueno, sesionLeo);
    }

    private static String sha256Hex(String texto) throws Exception {
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(texto.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(hash);
    }

    @Test
    void getCreaLaPantallaPorDefectoSinTokenNiDuplicar() throws Exception {
        Base b = preparar();
        MvcResult r = ApiPruebaSoporte.getConSesion(mockMvc, PANTALLA, b.dueno());
        assertEquals(200, ApiPruebaSoporte.estado(r), ApiPruebaSoporte.cuerpo(r));
        assertEquals("TV local", ApiPruebaSoporte.json(r, "$.nombre"));
        assertEquals(true, ApiPruebaSoporte.jsonCrudo(r, "$.activa"));
        assertEquals(false, ApiPruebaSoporte.jsonCrudo(r, "$.modoLigero"));
        assertNull(ApiPruebaSoporte.jsonCrudo(r, "$.youtubeUrl"));
        assertNull(ApiPruebaSoporte.jsonCrudo(r, "$.youtube"));
        assertEquals(false, ApiPruebaSoporte.jsonCrudo(r, "$.tieneEnlace"));
        assertNotNull(ApiPruebaSoporte.jsonCrudo(r, "$.id"));
        String cuerpo = ApiPruebaSoporte.cuerpo(r);
        assertFalse(cuerpo.contains("token"), "la config nunca devuelve token ni hash: " + cuerpo);
        assertFalse(cuerpo.contains("hash"));
        assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM pantalla", Integer.class));

        MvcResult otra = ApiPruebaSoporte.getConSesion(mockMvc, PANTALLA, b.dueno());
        assertEquals(200, ApiPruebaSoporte.estado(otra));
        assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM pantalla", Integer.class));
        Map<String, Object> fila = jdbcTemplate.queryForMap(
                "SELECT negocio_id, nombre, token_hash, youtube_url, activa, modo_ligero FROM pantalla");
        assertEquals(b.negocio().getId(), ((Number) fila.get("negocio_id")).longValue());
        assertEquals("TV local", fila.get("nombre"));
        assertNull(fila.get("token_hash"));
        assertNull(fila.get("youtube_url"));
        assertEquals(true, fila.get("activa"));
        assertEquals(false, fila.get("modo_ligero"));
    }

    @Test
    void putValidaYCanonicalizaYoutubeActivaNombreYAuditaSinTokens() throws Exception {
        Base b = preparar();
        ApiPruebaSoporte.getConSesion(mockMvc, PANTALLA, b.dueno());

        MvcResult video = ApiPruebaSoporte.putConSesion(mockMvc, PANTALLA, """
                {"youtubeUrl":"https://youtu.be/dQw4w9WgXcQ?t=3","activa":true,"nombre":"  TV   salón  ","modoLigero":true}
                """, b.dueno());
        assertEquals(200, ApiPruebaSoporte.estado(video), ApiPruebaSoporte.cuerpo(video));
        assertEquals("TV salón", ApiPruebaSoporte.json(video, "$.nombre"));
        assertEquals(true, ApiPruebaSoporte.jsonCrudo(video, "$.activa"));
        assertEquals(true, ApiPruebaSoporte.jsonCrudo(video, "$.modoLigero"));
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ", ApiPruebaSoporte.json(video, "$.youtubeUrl"));
        assertEquals("VIDEO", ApiPruebaSoporte.json(video, "$.youtube.tipo"));
        assertEquals("dQw4w9WgXcQ", ApiPruebaSoporte.json(video, "$.youtube.id"));
        Map<String, Object> fila = jdbcTemplate.queryForMap(
                "SELECT youtube_url, nombre, activa, modo_ligero FROM pantalla");
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ", fila.get("youtube_url"));
        assertEquals("TV salón", fila.get("nombre"));
        assertEquals(true, fila.get("modo_ligero"));

        List<Auditoria> auditorias = auditoriaRepository
                .findByNegocioIdAndEntidadAndEntidadIdOrderByCreadoEnAscIdAsc(
                        b.negocio().getId(), "pantalla", ((Number) ApiPruebaSoporte.jsonCrudo(video, "$.id")).longValue());
        assertEquals(1, auditorias.size());
        assertEquals("pantalla.configurar", auditorias.get(0).getAccion());
        assertTrue(auditorias.get(0).getDatosJson().contains("TV salón"));
        assertTrue(auditorias.get(0).getDatosJson().contains("https://www.youtube.com/watch?v=dQw4w9WgXcQ"));
        assertTrue(auditorias.get(0).getDatosJson().replace(" ", "").contains("\"modoLigero\":true"));
        assertFalse(auditorias.get(0).getDatosJson().toLowerCase().contains("token"));
        assertFalse(auditorias.get(0).getDatosJson().contains("token_hash"));
        // Actor dueño.
        Long actor = jdbcTemplate.queryForObject(
                "SELECT usuario_id FROM auditoria WHERE entidad = 'pantalla' AND accion = 'pantalla.configurar'",
                Long.class);
        assertEquals(usuarioRepository.findByCorreoConNegocio("admin@brooklyn.pe").get(0).getId(), actor);

        // Playlist de music.youtube.com → canónica PLAYLIST.
        MvcResult playlist = ApiPruebaSoporte.putConSesion(mockMvc, PANTALLA, """
                {"youtubeUrl":"https://music.youtube.com/playlist?list=PLabc_123-XYZ","activa":true}
                """, b.dueno());
        assertEquals(200, ApiPruebaSoporte.estado(playlist), ApiPruebaSoporte.cuerpo(playlist));
        assertEquals("https://www.youtube.com/playlist?list=PLabc_123-XYZ", ApiPruebaSoporte.json(playlist, "$.youtubeUrl"));
        assertEquals("PLAYLIST", ApiPruebaSoporte.json(playlist, "$.youtube.tipo"));
        assertEquals("PLabc_123-XYZ", ApiPruebaSoporte.json(playlist, "$.youtube.id"));
        // Sin nombre ni modoLigero en el body conserva los anteriores.
        assertEquals("TV salón", ApiPruebaSoporte.json(playlist, "$.nombre"));
        assertEquals(true, ApiPruebaSoporte.jsonCrudo(playlist, "$.modoLigero"));

        // URL inválida → 400, no guarda ni audita, y conserva la config previa.
        for (String url : new String[] {
                "https://vimeo.com/123",
                "javascript:alert(1)",
                "https://www.youtube.com/watch",
                "no es url"}) {
            MvcResult invalida = ApiPruebaSoporte.putConSesion(mockMvc, PANTALLA,
                    "{\"youtubeUrl\":\"" + url + "\",\"activa\":true}", b.dueno());
            assertEquals(400, ApiPruebaSoporte.estado(invalida), url + " → " + ApiPruebaSoporte.cuerpo(invalida));
            assertFalse(ApiPruebaSoporte.json(invalida, "$.mensaje").isBlank());
        }
        assertEquals("https://www.youtube.com/playlist?list=PLabc_123-XYZ",
                jdbcTemplate.queryForObject("SELECT youtube_url FROM pantalla", String.class));

        // activa null → 400; nombre vacío o > 80 → 400.
        assertEquals(400, ApiPruebaSoporte.estado(ApiPruebaSoporte.putConSesion(
                mockMvc, PANTALLA, "{\"youtubeUrl\":null}", b.dueno())));
        assertEquals(400, ApiPruebaSoporte.estado(ApiPruebaSoporte.putConSesion(
                mockMvc, PANTALLA, "{\"youtubeUrl\":null,\"activa\":true,\"nombre\":\"   \"}", b.dueno())));
        assertEquals(400, ApiPruebaSoporte.estado(ApiPruebaSoporte.putConSesion(
                mockMvc, PANTALLA, "{\"youtubeUrl\":null,\"activa\":true,\"nombre\":\"" + "x".repeat(81) + "\"}",
                b.dueno())));
        assertEquals(400, ApiPruebaSoporte.estado(ApiPruebaSoporte.putConSesion(
                mockMvc, PANTALLA, "{no-json", b.dueno())));

        // Vacío/null limpia la URL y activa=false se guarda; el nombre se conserva.
        MvcResult limpia = ApiPruebaSoporte.putConSesion(mockMvc, PANTALLA, """
                {"youtubeUrl":"   ","activa":false}
                """, b.dueno());
        assertEquals(200, ApiPruebaSoporte.estado(limpia), ApiPruebaSoporte.cuerpo(limpia));
        assertNull(ApiPruebaSoporte.jsonCrudo(limpia, "$.youtubeUrl"));
        assertNull(ApiPruebaSoporte.jsonCrudo(limpia, "$.youtube"));
        assertEquals(false, ApiPruebaSoporte.jsonCrudo(limpia, "$.activa"));
        assertEquals("TV salón", ApiPruebaSoporte.json(limpia, "$.nombre"));
        assertEquals(true, ApiPruebaSoporte.jsonCrudo(limpia, "$.modoLigero"));
        Map<String, Object> trasLimpiar = jdbcTemplate.queryForMap(
                "SELECT youtube_url, activa, nombre, modo_ligero FROM pantalla");
        assertNull(trasLimpiar.get("youtube_url"));
        assertEquals(false, trasLimpiar.get("activa"));
        assertEquals("TV salón", trasLimpiar.get("nombre"));
        assertEquals(true, trasLimpiar.get("modo_ligero"));

        // null explícito también limpia.
        ApiPruebaSoporte.putConSesion(mockMvc, PANTALLA, """
                {"youtubeUrl":"https://youtu.be/abc123","activa":true}
                """, b.dueno());
        MvcResult nulo = ApiPruebaSoporte.putConSesion(mockMvc, PANTALLA, """
                {"youtubeUrl":null,"activa":true}
                """, b.dueno());
        assertEquals(200, ApiPruebaSoporte.estado(nulo), ApiPruebaSoporte.cuerpo(nulo));
        assertNull(ApiPruebaSoporte.jsonCrudo(nulo, "$.youtubeUrl"));
        assertNull(jdbcTemplate.queryForObject("SELECT youtube_url FROM pantalla", String.class));

        // modoLigero explícito en false se guarda y se devuelve.
        MvcResult normal = ApiPruebaSoporte.putConSesion(mockMvc, PANTALLA, """
                {"youtubeUrl":null,"activa":true,"modoLigero":false}
                """, b.dueno());
        assertEquals(200, ApiPruebaSoporte.estado(normal), ApiPruebaSoporte.cuerpo(normal));
        assertEquals(false, ApiPruebaSoporte.jsonCrudo(normal, "$.modoLigero"));
        assertEquals(false, jdbcTemplate.queryForObject("SELECT modo_ligero FROM pantalla", Boolean.class));
    }

    @Test
    void enlaceSeMuestraUnaVezGuardaHashSha256YRotarInvalidaElAnterior() throws Exception {
        Base b = preparar();
        ApiPruebaSoporte.getConSesion(mockMvc, PANTALLA, b.dueno());

        MvcResult primero = ApiPruebaSoporte.postConSesion(mockMvc, PANTALLA + "/enlace", null, b.dueno());
        assertEquals(200, ApiPruebaSoporte.estado(primero), ApiPruebaSoporte.cuerpo(primero));
        String urlTv1 = ApiPruebaSoporte.json(primero, "$.urlTv");
        assertTrue(urlTv1.matches("^/tv/[A-Za-z0-9_-]{43}$"), "urlTv inesperada: " + urlTv1);
        String token1 = urlTv1.substring("/tv/".length());
        String hash1 = sha256Hex(token1);
        assertTrue(hash1.matches("^[0-9a-f]{64}$"));
        assertNotEquals(token1, hash1);

        String hashBd1 = jdbcTemplate.queryForObject("SELECT token_hash FROM pantalla", String.class);
        assertEquals(hash1, hashBd1, "en base solo se guarda el SHA-256 hex del token");
        assertEquals(64, hashBd1.length());
        assertFalse(hashBd1.equals(token1));
        String cuerpo1 = ApiPruebaSoporte.cuerpo(primero);
        assertFalse(cuerpo1.contains(hash1), "la respuesta no incluye el hash");
        assertFalse(cuerpo1.toLowerCase().contains("hash"));

        // Auditoría del enlace: actor dueño y sin token ni hash en datos_json.
        List<Auditoria> auditoriasEnlace = auditoriaRepository
                .findByNegocioIdAndEntidadAndEntidadIdOrderByCreadoEnAscIdAsc(
                        b.negocio().getId(), "pantalla", jdbcTemplate.queryForObject(
                                "SELECT id FROM pantalla", Long.class));
        assertEquals(1, auditoriasEnlace.size());
        assertEquals("pantalla.rotar_enlace", auditoriasEnlace.get(0).getAccion());
        String datos1 = auditoriasEnlace.get(0).getDatosJson();
        assertFalse(datos1.contains(token1), "la auditoría nunca guarda el token");
        assertFalse(datos1.contains(hash1), "la auditoría nunca guarda el hash");
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT usuario_id FROM auditoria WHERE accion = 'pantalla.rotar_enlace' LIMIT 1", Long.class));

        // GET posterior indica que hay enlace activo pero no lo muestra ni devuelve token/hash.
        MvcResult config = ApiPruebaSoporte.getConSesion(mockMvc, PANTALLA, b.dueno());
        assertEquals(true, ApiPruebaSoporte.jsonCrudo(config, "$.tieneEnlace"));
        String cuerpoConfig = ApiPruebaSoporte.cuerpo(config);
        assertFalse(cuerpoConfig.contains(token1));
        assertFalse(cuerpoConfig.contains(hash1));

        // El enlace público funciona sin sesión para el token vigente.
        MvcResult publico1 = mockMvc.perform(get("/api/publico/tv/" + token1)).andReturn();
        assertEquals(200, ApiPruebaSoporte.estado(publico1), ApiPruebaSoporte.cuerpo(publico1));

        // Rotar: token nuevo distinto, hash nuevo en base, el anterior deja de servir (404).
        MvcResult segundo = ApiPruebaSoporte.postConSesion(mockMvc, PANTALLA + "/enlace", null, b.dueno());
        assertEquals(200, ApiPruebaSoporte.estado(segundo), ApiPruebaSoporte.cuerpo(segundo));
        String urlTv2 = ApiPruebaSoporte.json(segundo, "$.urlTv");
        String token2 = urlTv2.substring("/tv/".length());
        assertTrue(token2.matches("^[A-Za-z0-9_-]{43}$"));
        assertNotEquals(token1, token2);
        assertEquals(sha256Hex(token2), jdbcTemplate.queryForObject("SELECT token_hash FROM pantalla", String.class));
        assertNotEquals(hash1, jdbcTemplate.queryForObject("SELECT token_hash FROM pantalla", String.class));

        MvcResult viejo = mockMvc.perform(get("/api/publico/tv/" + token1)).andReturn();
        assertEquals(404, ApiPruebaSoporte.estado(viejo));
        assertEquals("Enlace de pantalla no válido", ApiPruebaSoporte.json(viejo, "$.mensaje"));
        MvcResult nuevo = mockMvc.perform(get("/api/publico/tv/" + token2)).andReturn();
        assertEquals(200, ApiPruebaSoporte.estado(nuevo), ApiPruebaSoporte.cuerpo(nuevo));

        // Dos auditorías de rotación, ninguna con tokens/hashes.
        List<Auditoria> todas = auditoriaRepository
                .findByNegocioIdAndEntidadAndEntidadIdOrderByCreadoEnAscIdAsc(
                        b.negocio().getId(), "pantalla", jdbcTemplate.queryForObject(
                                "SELECT id FROM pantalla", Long.class));
        assertEquals(2, todas.size());
        for (Auditoria auditoria : todas) {
            assertEquals("pantalla.rotar_enlace", auditoria.getAccion());
            assertFalse(auditoria.getDatosJson().contains(token1));
            assertFalse(auditoria.getDatosJson().contains(token2));
            assertFalse(auditoria.getDatosJson().contains(hash1));
        }
    }

    @Test
    void permisosCsrfYTamanoDeToken() throws Exception {
        Base b = preparar();
        // Sin sesión → 401 en todos los verbos (con CSRF válido para que no responda el filtro CSRF).
        MvcResult sinSesionGet = mockMvc.perform(get(PANTALLA)).andReturn();
        assertEquals(401, ApiPruebaSoporte.estado(sinSesionGet));
        assertEquals("No autenticado", ApiPruebaSoporte.json(sinSesionGet, "$.mensaje"));
        jakarta.servlet.http.Cookie csrfAnon = ApiPruebaSoporte.obtenerCsrf(mockMvc);
        MvcResult sinSesionPut = mockMvc.perform(ApiPruebaSoporte.conCsrf(put(PANTALLA)
                .contentType(MediaType.APPLICATION_JSON).content("{\"activa\":true}"), csrfAnon)).andReturn();
        assertEquals(401, ApiPruebaSoporte.estado(sinSesionPut));
        assertEquals("No autenticado", ApiPruebaSoporte.json(sinSesionPut, "$.mensaje"));
        MvcResult sinSesionPost = mockMvc.perform(ApiPruebaSoporte.conCsrf(
                post(PANTALLA + "/enlace"), csrfAnon)).andReturn();
        assertEquals(401, ApiPruebaSoporte.estado(sinSesionPost));
        assertEquals("No autenticado", ApiPruebaSoporte.json(sinSesionPost, "$.mensaje"));

        // Barbero → 403 en todos los verbos.
        MvcResult barberoGet = ApiPruebaSoporte.getConSesion(mockMvc, PANTALLA, b.leo());
        assertEquals(403, ApiPruebaSoporte.estado(barberoGet));
        assertEquals("Acceso denegado", ApiPruebaSoporte.json(barberoGet, "$.mensaje"));
        assertEquals(403, ApiPruebaSoporte.estado(ApiPruebaSoporte.putConSesion(
                mockMvc, PANTALLA, "{\"activa\":true}", b.leo())));
        assertEquals(403, ApiPruebaSoporte.estado(ApiPruebaSoporte.postConSesion(
                mockMvc, PANTALLA + "/enlace", null, b.leo())));
        assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM pantalla", Integer.class));

        // Dueño sin CSRF → 403 con mensaje de CSRF; con CSRF → OK.
        MvcResult sinCsrfPut = mockMvc.perform(put(PANTALLA)
                .session(b.dueno().sesion())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"activa\":true}")).andReturn();
        assertEquals(403, ApiPruebaSoporte.estado(sinCsrfPut));
        assertEquals("Token CSRF inválido o ausente", ApiPruebaSoporte.json(sinCsrfPut, "$.mensaje"));
        MvcResult sinCsrfPost = mockMvc.perform(post(PANTALLA + "/enlace")
                .session(b.dueno().sesion())).andReturn();
        assertEquals(403, ApiPruebaSoporte.estado(sinCsrfPost));
        assertEquals("Token CSRF inválido o ausente", ApiPruebaSoporte.json(sinCsrfPost, "$.mensaje"));
    }
}
