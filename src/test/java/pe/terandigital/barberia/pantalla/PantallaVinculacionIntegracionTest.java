package pe.terandigital.barberia.pantalla;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Map;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.publico.PublicoBaseIntegracionTest;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte.SesionPrueba;
import pe.terandigital.barberia.soporte.RelojMutableConfig;

/**
 * Vinculacion de la TV por codigo de 6 digitos: la TV pide su solicitud (PENDIENTE), muestra el
 * codigo, el dueno lo aprueba (con sesion DUENO + CSRF) y el token de la solicitud pasa a ser el
 * token del enlace; la TV consulta el estado (APROBADA) y ya puede leer la agenda con ese token.
 * Codigo incorrecto/vencido no vincula; una solicitud nueva o rotar el enlace invalida la
 * anterior; nunca se exponen token/hash en las respuestas de administracion.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(RelojMutableConfig.class)
class PantallaVinculacionIntegracionTest extends PublicoBaseIntegracionTest {

    private static final String CREAR = "/api/publico/tv/vinculaciones";
    private static final String VINCULAR = "/api/admin/pantalla/vincular";
    private static final String ENLACE = "/api/admin/pantalla/enlace";

    private SesionPrueba admin() throws Exception {
        return ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");
    }

    private MvcResult crearSolicitud() throws Exception {
        MvcResult r = mockMvc.perform(post(CREAR))
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andReturn();
        assertEquals(200, ApiPruebaSoporte.estado(r), ApiPruebaSoporte.cuerpo(r));
        return r;
    }

    private MvcResult estado(String solicitudToken) throws Exception {
        return mockMvc.perform(get(CREAR + "/" + solicitudToken))
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andReturn();
    }

    private static String sha256Hex(String texto) throws Exception {
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(texto.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(hash);
    }

    private static String codigoIncorrecto(String codigo) {
        return "000000".equals(codigo) ? "000001" : "000000";
    }

    @Test
    void tvPideCodigoYAlAprobarloSuSolicitudPasaASerElTokenDelEnlace() throws Exception {
        SesionPrueba dueno = admin();

        // Un enlace anterior vigente debe dejar de servir cuando se vincula la TV.
        MvcResult enlace = ApiPruebaSoporte.postConSesion(mockMvc, ENLACE, null, dueno);
        assertEquals(200, ApiPruebaSoporte.estado(enlace), ApiPruebaSoporte.cuerpo(enlace));
        String tokenViejo = ApiPruebaSoporte.json(enlace, "$.urlTv").substring("/tv/".length());

        MvcResult creada = crearSolicitud();
        String codigo = ApiPruebaSoporte.json(creada, "$.codigo");
        String solicitudToken = ApiPruebaSoporte.json(creada, "$.solicitudToken");
        assertTrue(codigo.matches("\\d{6}"), "codigo de 6 digitos: " + codigo);
        assertEquals(43, solicitudToken.length());
        assertNotNull(ApiPruebaSoporte.jsonCrudo(creada, "$.expiraEn"));

        MvcResult pendiente = estado(solicitudToken);
        assertEquals(200, ApiPruebaSoporte.estado(pendiente));
        assertEquals("PENDIENTE", ApiPruebaSoporte.json(pendiente, "$.estado"));

        // Antes de aprobar, el token de la solicitud no abre la agenda.
        assertEquals(404, mockMvc.perform(get("/api/publico/tv/" + solicitudToken)).andReturn()
                .getResponse().getStatus());

        MvcResult aprobada = ApiPruebaSoporte.postConSesion(
                mockMvc, VINCULAR, "{\"codigo\":\"" + codigo + "\"}", dueno);
        assertEquals(200, ApiPruebaSoporte.estado(aprobada), ApiPruebaSoporte.cuerpo(aprobada));
        assertEquals(true, ApiPruebaSoporte.jsonCrudo(aprobada, "$.tieneEnlace"));
        String cuerpo = ApiPruebaSoporte.cuerpo(aprobada);
        assertFalse(cuerpo.contains("token"), "no debe exponer token/hash: " + cuerpo);
        assertFalse(cuerpo.contains("hash"));

        MvcResult estadoAprobado = estado(solicitudToken);
        assertEquals(200, ApiPruebaSoporte.estado(estadoAprobado));
        assertEquals("APROBADA", ApiPruebaSoporte.json(estadoAprobado, "$.estado"));

        // El token que ya tenia la TV ahora sirve para leer la agenda publica.
        MvcResult tv = mockMvc.perform(get("/api/publico/tv/" + solicitudToken)).andReturn();
        assertEquals(200, ApiPruebaSoporte.estado(tv), ApiPruebaSoporte.cuerpo(tv));
        assertEquals("brooklyn", ApiPruebaSoporte.json(tv, "$.negocio.slug"));
        assertEquals(404, mockMvc.perform(get("/api/publico/tv/" + tokenViejo)).andReturn()
                .getResponse().getStatus());

        Map<String, Object> fila = jdbcTemplate.queryForMap(
                "SELECT token_hash, vinculacion_solicitud_hash, vinculacion_codigo_hash, "
                        + "vinculacion_expira_en, vinculacion_aprobada_en, activa FROM pantalla");
        assertEquals(sha256Hex(solicitudToken), fila.get("token_hash"));
        assertEquals(sha256Hex(solicitudToken), fila.get("vinculacion_solicitud_hash"));
        assertNull(fila.get("vinculacion_codigo_hash"));
        assertNull(fila.get("vinculacion_expira_en"));
        assertNotNull(fila.get("vinculacion_aprobada_en"));

        // El codigo ya usado no vuelve a aprobarse.
        MvcResult reuso = ApiPruebaSoporte.postConSesion(
                mockMvc, VINCULAR, "{\"codigo\":\"" + codigo + "\"}", dueno);
        assertEquals(400, ApiPruebaSoporte.estado(reuso));

        Integer auditadas = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auditoria WHERE accion = 'pantalla.vincular'", Integer.class);
        assertEquals(1, auditadas);
        String datos = jdbcTemplate.queryForObject(
                "SELECT datos_json FROM auditoria WHERE accion = 'pantalla.vincular'", String.class);
        assertFalse(datos.toLowerCase().contains("hash"));
        assertFalse(datos.toLowerCase().contains("\"token\""));
    }

    @Test
    void codigoIncorrectoOVencidoNoVincula() throws Exception {
        SesionPrueba dueno = admin();
        MvcResult creada = crearSolicitud();
        String codigo = ApiPruebaSoporte.json(creada, "$.codigo");
        String solicitudToken = ApiPruebaSoporte.json(creada, "$.solicitudToken");

        MvcResult incorrecto = ApiPruebaSoporte.postConSesion(
                mockMvc, VINCULAR, "{\"codigo\":\"" + codigoIncorrecto(codigo) + "\"}", dueno);
        assertEquals(400, ApiPruebaSoporte.estado(incorrecto));
        assertTrue(ApiPruebaSoporte.cuerpo(incorrecto).contains("incorrecto"));
        assertEquals("PENDIENTE",
                ApiPruebaSoporte.json(estado(solicitudToken), "$.estado"));

        // Validaciones de formato (sin tocar la solicitud).
        assertEquals(400, ApiPruebaSoporte.estado(ApiPruebaSoporte.postConSesion(
                mockMvc, VINCULAR, "{\"codigo\":\"123\"}", dueno)));
        assertEquals(400, ApiPruebaSoporte.estado(ApiPruebaSoporte.postConSesion(
                mockMvc, VINCULAR, "{\"codigo\":\"abcdef\"}", dueno)));

        // Vence la solicitud (el reloj de prueba avanza 11 minutos).
        reloj.avanzar(Duration.ofMinutes(11));
        assertEquals("EXPIRADA", ApiPruebaSoporte.json(estado(solicitudToken), "$.estado"));
        MvcResult vencido = ApiPruebaSoporte.postConSesion(
                mockMvc, VINCULAR, "{\"codigo\":\"" + codigo + "\"}", dueno);
        assertEquals(400, ApiPruebaSoporte.estado(vencido));
        assertTrue(ApiPruebaSoporte.cuerpo(vencido).contains("venci"));
        assertEquals(404, mockMvc.perform(get("/api/publico/tv/" + solicitudToken)).andReturn()
                .getResponse().getStatus());
    }

    @Test
    void nuevaSolicitudYRrotarElEnlaceInvalidanLaPendiente() throws Exception {
        SesionPrueba dueno = admin();
        MvcResult primera = crearSolicitud();
        String codigo1 = ApiPruebaSoporte.json(primera, "$.codigo");
        String token1 = ApiPruebaSoporte.json(primera, "$.solicitudToken");
        MvcResult segunda = crearSolicitud();
        String codigo2 = ApiPruebaSoporte.json(segunda, "$.codigo");
        String token2 = ApiPruebaSoporte.json(segunda, "$.solicitudToken");
        assertNotEquals(token1, token2);

        assertEquals(404, ApiPruebaSoporte.estado(estado(token1)));
        assertEquals(400, ApiPruebaSoporte.estado(ApiPruebaSoporte.postConSesion(
                mockMvc, VINCULAR, "{\"codigo\":\"" + codigo1 + "\"}", dueno)));
        assertEquals(200, ApiPruebaSoporte.estado(ApiPruebaSoporte.postConSesion(
                mockMvc, VINCULAR, "{\"codigo\":\"" + codigo2 + "\"}", dueno)));
        assertEquals("APROBADA", ApiPruebaSoporte.json(estado(token2), "$.estado"));

        // Rotar el enlace reemplaza el token vinculado y limpia la solicitud.
        MvcResult rotado = ApiPruebaSoporte.postConSesion(mockMvc, ENLACE, null, dueno);
        assertEquals(200, ApiPruebaSoporte.estado(rotado));
        assertEquals(404, mockMvc.perform(get("/api/publico/tv/" + token2)).andReturn()
                .getResponse().getStatus());
        assertEquals(404, ApiPruebaSoporte.estado(estado(token2)));
    }

    @Test
    void vincularExigeSesionDuenoYCsrfYNoExponePermisosA_barbero() throws Exception {
        SesionPrueba dueno = admin();
        SesionPrueba leo = ApiPruebaSoporte.iniciarSesion(mockMvc, "leo@brooklyn.pe", "Barbero2026!");
        MvcResult creada = crearSolicitud();
        String codigo = ApiPruebaSoporte.json(creada, "$.codigo");

        // Sin sesion: 401 (con CSRF valido para que no responda el filtro CSRF).
        Cookie csrfAnon = ApiPruebaSoporte.obtenerCsrf(mockMvc);
        assertEquals(401, ApiPruebaSoporte.estado(mockMvc.perform(ApiPruebaSoporte.conCsrf(
                        post(VINCULAR)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"codigo\":\"" + codigo + "\"}"),
                        csrfAnon))
                .andReturn()));
        // Barberos no pueden aprobar (403 incluso con CSRF).
        assertEquals(403, ApiPruebaSoporte.estado(ApiPruebaSoporte.postConSesion(
                mockMvc, VINCULAR, "{\"codigo\":\"" + codigo + "\"}", leo)));
        // Dueño sin CSRF: 403.
        assertEquals(403, mockMvc.perform(post(VINCULAR)
                        .session(dueno.sesion())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codigo\":\"" + codigo + "\"}"))
                .andReturn().getResponse().getStatus());
    }
}
