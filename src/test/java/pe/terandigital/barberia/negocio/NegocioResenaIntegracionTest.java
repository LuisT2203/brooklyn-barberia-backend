package pe.terandigital.barberia.negocio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.model.Auditoria;
import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte.SesionPrueba;
import pe.terandigital.barberia.soporte.BaseIntegracionTest;

import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.model.RolUsuario;
/**
 * Link de resena configurable (negocio.url_resena): solo el dueno lo edita (GET/PUT
 * /api/admin/negocio/resena), valida http/https de hasta 500, vacio/null limpia, audita
 * negocio.configurar_resena, y el barbero lo lee sin permisos de dueno (por
 * /api/barbero/negocio/resena y en su perfil). Sin envio automatico ni cooldown.
 */
@SpringBootTest
@AutoConfigureMockMvc
class NegocioResenaIntegracionTest extends BaseIntegracionTest {

    private static final String RESENA_ADMIN = "/api/admin/negocio/resena";
    private static final String RESENA_BARBERO = "/api/barbero/negocio/resena";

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

    @Test
    void duenoLeeGuardaValidaLimpiaYAuditaLaResena() throws Exception {
        Base b = preparar();

        // Default: null; el negocio del dueño también expone urlResena (null).
        MvcResult inicial = ApiPruebaSoporte.getConSesion(mockMvc, RESENA_ADMIN, b.dueno());
        assertEquals(200, ApiPruebaSoporte.estado(inicial), ApiPruebaSoporte.cuerpo(inicial));
        assertNull(ApiPruebaSoporte.jsonCrudo(inicial, "$.urlResena"));
        MvcResult negocio = ApiPruebaSoporte.getConSesion(mockMvc, "/api/admin/negocio", b.dueno());
        assertEquals(200, ApiPruebaSoporte.estado(negocio));
        assertTrue(ApiPruebaSoporte.cuerpo(negocio).contains("\"urlResena\":null"));

        String url = "https://www.google.com/maps/place/Brooklyn+Barber%C3%ADa/@-12.09,-77.07,17z/data=xyz";
        MvcResult guardar = ApiPruebaSoporte.putConSesion(mockMvc, RESENA_ADMIN,
                "{\"urlResena\":\"  " + url + "  \"}", b.dueno());
        assertEquals(200, ApiPruebaSoporte.estado(guardar), ApiPruebaSoporte.cuerpo(guardar));
        assertEquals(url, ApiPruebaSoporte.json(guardar, "$.urlResena"));
        assertEquals(url, jdbcTemplate.queryForObject(
                "SELECT url_resena FROM negocio WHERE id = ?", String.class, b.negocio().getId()));

        // Auditoría con actor dueño y el dato guardado.
        List<Auditoria> auditorias = auditoriaRepository
                .findByNegocioIdAndEntidadAndEntidadIdOrderByCreadoEnAscIdAsc(
                        b.negocio().getId(), "negocio", b.negocio().getId());
        assertEquals(1, auditorias.size());
        assertEquals("negocio.configurar_resena", auditorias.get(0).getAccion());
        assertTrue(auditorias.get(0).getDatosJson().contains("google.com/maps"));
        assertEquals(usuarioRepository.findByCorreoConNegocio("admin@brooklyn.pe").get(0).getId(),
                jdbcTemplate.queryForObject(
                        "SELECT usuario_id FROM auditoria WHERE accion = 'negocio.configurar_resena' LIMIT 1",
                        Long.class));

        // Cualquier http/https es válido (otra URL, WhatsApp, etc.).
        MvcResult otra = ApiPruebaSoporte.putConSesion(mockMvc, RESENA_ADMIN,
                "{\"urlResena\":\"http://g.page/r/abc/resena\"}", b.dueno());
        assertEquals(200, ApiPruebaSoporte.estado(otra), ApiPruebaSoporte.cuerpo(otra));
        assertEquals("http://g.page/r/abc/resena", ApiPruebaSoporte.json(otra, "$.urlResena"));
        assertEquals("http://g.page/r/abc/resena", jdbcTemplate.queryForObject(
                "SELECT url_resena FROM negocio WHERE id = ?", String.class, b.negocio().getId()));

        // Inválidas: esquemas no http(s), sin host, mal formadas o > 500 → 400 y no cambia.
        for (String invalida : new String[] {
                "javascript:alert(1)",
                "data:text/html,hola",
                "ftp://ejemplo.com/resena",
                "mailto:hola@brooklyn.pe",
                "https://",
                "no es una url",
                "www.google.com/maps",
                "https://ejemplo.com/" + "a".repeat(500)}) {
            String json = "{\"urlResena\":\"" + invalida.replace("\"", "\\\"") + "\"}";
            MvcResult r = ApiPruebaSoporte.putConSesion(mockMvc, RESENA_ADMIN, json, b.dueno());
            assertEquals(400, ApiPruebaSoporte.estado(r), invalida + " → " + ApiPruebaSoporte.cuerpo(r));
            assertFalse(ApiPruebaSoporte.json(r, "$.mensaje").isBlank());
        }
        assertEquals("http://g.page/r/abc/resena", jdbcTemplate.queryForObject(
                "SELECT url_resena FROM negocio WHERE id = ?", String.class, b.negocio().getId()));

        // Limpiar: vacío, null, o sin body → null y audita.
        MvcResult vacio = ApiPruebaSoporte.putConSesion(mockMvc, RESENA_ADMIN,
                "{\"urlResena\":\"   \"}", b.dueno());
        assertEquals(200, ApiPruebaSoporte.estado(vacio), ApiPruebaSoporte.cuerpo(vacio));
        assertNull(ApiPruebaSoporte.jsonCrudo(vacio, "$.urlResena"));
        assertNull(jdbcTemplate.queryForObject(
                "SELECT url_resena FROM negocio WHERE id = ?", String.class, b.negocio().getId()));

        ApiPruebaSoporte.putConSesion(mockMvc, RESENA_ADMIN, "{\"urlResena\":\"https://maps.app.goo.gl/xyz\"}", b.dueno());
        MvcResult nulo = ApiPruebaSoporte.putConSesion(mockMvc, RESENA_ADMIN,
                "{\"urlResena\":null}", b.dueno());
        assertEquals(200, ApiPruebaSoporte.estado(nulo), ApiPruebaSoporte.cuerpo(nulo));
        assertNull(ApiPruebaSoporte.jsonCrudo(nulo, "$.urlResena"));

        ApiPruebaSoporte.putConSesion(mockMvc, RESENA_ADMIN, "{\"urlResena\":\"https://maps.app.goo.gl/xyz\"}", b.dueno());
        MvcResult sinBody = ApiPruebaSoporte.putConSesion(mockMvc, RESENA_ADMIN, "null", b.dueno());
        assertEquals(200, ApiPruebaSoporte.estado(sinBody), ApiPruebaSoporte.cuerpo(sinBody));
        assertNull(ApiPruebaSoporte.jsonCrudo(sinBody, "$.urlResena"));
        assertNull(jdbcTemplate.queryForObject(
                "SELECT url_resena FROM negocio WHERE id = ?", String.class, b.negocio().getId()));
    }

    @Test
    void barberoObtieneLaResenaSinPermisosDeDuenoYSigueFuncionandoSinUrl() throws Exception {
        Base b = preparar();

        // Sin configurar: null para ambos roles (no rompe).
        MvcResult barberoNull = ApiPruebaSoporte.getConSesion(mockMvc, RESENA_BARBERO, b.leo());
        assertEquals(200, ApiPruebaSoporte.estado(barberoNull), ApiPruebaSoporte.cuerpo(barberoNull));
        assertNull(ApiPruebaSoporte.jsonCrudo(barberoNull, "$.urlResena"));
        MvcResult perfilNull = ApiPruebaSoporte.getConSesion(mockMvc, "/api/barbero/perfil", b.leo());
        assertEquals(200, ApiPruebaSoporte.estado(perfilNull));
        assertTrue(ApiPruebaSoporte.cuerpo(perfilNull).contains("\"urlResena\":null"));

        // El dueño configura la URL; el barbero la lee por su endpoint y en su perfil.
        String url = "https://maps.app.goo.gl/resena-demo";
        MvcResult guardar = ApiPruebaSoporte.putConSesion(mockMvc, RESENA_ADMIN,
                "{\"urlResena\":\"" + url + "\"}", b.dueno());
        assertEquals(200, ApiPruebaSoporte.estado(guardar), ApiPruebaSoporte.cuerpo(guardar));

        MvcResult barbero = ApiPruebaSoporte.getConSesion(mockMvc, RESENA_BARBERO, b.leo());
        assertEquals(200, ApiPruebaSoporte.estado(barbero), ApiPruebaSoporte.cuerpo(barbero));
        assertEquals(url, ApiPruebaSoporte.json(barbero, "$.urlResena"));
        MvcResult perfil = ApiPruebaSoporte.getConSesion(mockMvc, "/api/barbero/perfil", b.leo());
        assertEquals(200, ApiPruebaSoporte.estado(perfil));
        assertEquals(url, ApiPruebaSoporte.json(perfil, "$.negocio.urlResena"));
        assertFalse(ApiPruebaSoporte.cuerpo(perfil).contains("contrasenaHash"));

        // El barbero no puede editar la reseña ni usar el endpoint del dueño → 403.
        MvcResult barberoPut = ApiPruebaSoporte.putConSesion(mockMvc, RESENA_ADMIN,
                "{\"urlResena\":\"https://evil.example\"}", b.leo());
        assertEquals(403, ApiPruebaSoporte.estado(barberoPut));
        assertEquals("Acceso denegado", ApiPruebaSoporte.json(barberoPut, "$.mensaje"));
        assertEquals(403, ApiPruebaSoporte.estado(
                ApiPruebaSoporte.getConSesion(mockMvc, RESENA_ADMIN, b.leo())));
        assertEquals(403, ApiPruebaSoporte.estado(
                ApiPruebaSoporte.getConSesion(mockMvc, RESENA_BARBERO, b.dueno())));
        assertEquals(url, jdbcTemplate.queryForObject(
                "SELECT url_resena FROM negocio WHERE id = ?", String.class, b.negocio().getId()));
        assertEquals(1, auditoriaRepository
                .findByNegocioIdAndEntidadAndEntidadIdOrderByCreadoEnAscIdAsc(
                        b.negocio().getId(), "negocio", b.negocio().getId()).size());

        // Sin sesión → 401 en ambos.
        assertEquals(401, ApiPruebaSoporte.estado(mockMvc.perform(get(RESENA_BARBERO)).andReturn()));
        assertEquals(401, ApiPruebaSoporte.estado(mockMvc.perform(get(RESENA_ADMIN)).andReturn()));

        // PUT sin CSRF del dueño → 403.
        MvcResult sinCsrf = mockMvc.perform(put(RESENA_ADMIN)
                        .session(b.dueno().sesion())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"urlResena\":\"https://maps.app.goo.gl/otra\"}"))
                .andReturn();
        assertEquals(403, ApiPruebaSoporte.estado(sinCsrf));
        assertEquals("Token CSRF inválido o ausente", ApiPruebaSoporte.json(sinCsrf, "$.mensaje"));
        assertEquals(url, jdbcTemplate.queryForObject(
                "SELECT url_resena FROM negocio WHERE id = ?", String.class, b.negocio().getId()));

        // La ruta admin sigue existiendo con PUT (no 404/405) para CSRF ausente y barbero.
        assertEquals(403, ApiPruebaSoporte.estado(mockMvc.perform(post(RESENA_ADMIN)
                .session(b.dueno().sesion())).andReturn()));

        // Negocio B aislado: su reseña es independiente.
        Negocio otro = guardarNegocio("otra", "Otra Barbería");
        guardarAdmin(otro, "admin@otra.pe", "OtraClave2026!", "Admin B",
                pe.terandigital.barberia.model.RolUsuario.DUENO, true);
        SesionPrueba duenoB = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@otra.pe", "OtraClave2026!");
        MvcResult resenaB = ApiPruebaSoporte.getConSesion(mockMvc, RESENA_ADMIN, duenoB);
        assertEquals(200, ApiPruebaSoporte.estado(resenaB));
        assertNull(ApiPruebaSoporte.jsonCrudo(resenaB, "$.urlResena"));

        // Limpiar la reseña de A vuelve a null para el barbero.
        ApiPruebaSoporte.putConSesion(mockMvc, RESENA_ADMIN, "{\"urlResena\":null}", b.dueno());
        MvcResult barberoLimpio = ApiPruebaSoporte.getConSesion(mockMvc, RESENA_BARBERO, b.leo());
        assertNull(ApiPruebaSoporte.jsonCrudo(barberoLimpio, "$.urlResena"));
    }
}
