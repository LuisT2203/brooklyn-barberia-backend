package pe.terandigital.barberia.agenda;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import jakarta.servlet.http.Cookie;

import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte.SesionPrueba;
import pe.terandigital.barberia.soporte.BaseIntegracionTest;
import pe.terandigital.barberia.model.RolUsuario;

import pe.terandigital.barberia.model.Bloqueo;
import pe.terandigital.barberia.model.Cita;
/**
 * Bloqueos de agenda: hora local del negocio ↔ UTC, alcance negocio/barbero, orden, validaciones,
 * borrado, permisos y aislamiento multi-negocio.
 */
@SpringBootTest
@AutoConfigureMockMvc
class BloqueoAgendaIntegracionTest extends BaseIntegracionTest {

    private static final String RUTA = "/api/admin/bloqueos";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void crearListarYEliminarBloqueosConConversionLocalUtc() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocio);
        Barbero leo = guardarBarbero(negocio, "Leo", true, 1);
        Barbero dani = guardarBarbero(negocio, "Dani", true, 2);
        SesionPrueba sesion = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");

        mockMvc.perform(get(RUTA).session(sesion.sesion()))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$", hasSize(0)));

        // 1) Bloqueo de todo el negocio: 2026-12-24 10:00 hora Lima = 15:00 UTC.
        MvcResult creadoNegocio = ApiPruebaSoporte.postConSesion(mockMvc, RUTA, """
                {"barberoId":null,"inicio":"2026-12-24T10:00","fin":"2026-12-24T21:00","motivo":"Feriado"}
                """, sesion);
        assertEquals(201, estado(creadoNegocio), cuerpo(creadoNegocio));
        long idNegocio = ((Number) ApiPruebaSoporte.jsonCrudo(creadoNegocio, "$.id")).longValue();
        assertNull(ApiPruebaSoporte.jsonCrudo(creadoNegocio, "$.barberoId"));
        assertNull(ApiPruebaSoporte.jsonCrudo(creadoNegocio, "$.barberoNombre"));
        assertEquals("2026-12-24T10:00", ApiPruebaSoporte.json(creadoNegocio, "$.inicio"));
        assertEquals("2026-12-24T21:00", ApiPruebaSoporte.json(creadoNegocio, "$.fin"));
        assertEquals("Feriado", ApiPruebaSoporte.json(creadoNegocio, "$.motivo"));
        String body = cuerpo(creadoNegocio);
        assertTrue(body.contains("\"inicio\":\"2026-12-24T10:00\""), "inicio local sin offset: " + body);
        assertTrue(!body.contains("15:00") && !body.contains("-05:00") && !body.contains("Z\""),
                "la API no debe exponer UTC ni offset: " + body);

        // En la base se guardó en UTC (DATETIME literal): 15:00 y 02:00 del día siguiente.
        assertEquals("2026-12-24 15:00:00", fechaHoraBd(idNegocio, "inicio"));
        assertEquals("2026-12-25 02:00:00", fechaHoraBd(idNegocio, "fin"));
        Bloqueo enBd = bloqueoRepository.findById(idNegocio).orElseThrow();
        assertEquals(Instant.parse("2026-12-24T15:00:00Z"), enBd.getInicio());
        assertEquals(Instant.parse("2026-12-25T02:00:00Z"), enBd.getFin());
        assertEquals(negocio.getId(), enBd.getNegocio().getId());
        assertNull(enBd.getBarbero());

        // 2) Bloqueo de un barbero (Leo) con motivo con espacios: se recorta.
        MvcResult creadoLeo = ApiPruebaSoporte.postConSesion(mockMvc, RUTA, """
                {"barberoId":%d,"inicio":"2026-12-26T09:00","fin":"2026-12-26T11:30","motivo":"  Cita médica  "}
                """.formatted(leo.getId()), sesion);
        assertEquals(201, estado(creadoLeo), cuerpo(creadoLeo));
        long idLeo = ((Number) ApiPruebaSoporte.jsonCrudo(creadoLeo, "$.id")).longValue();
        assertEquals(leo.getId().intValue(), ((Number) ApiPruebaSoporte.jsonCrudo(creadoLeo, "$.barberoId")).intValue());
        assertEquals("Leo", ApiPruebaSoporte.json(creadoLeo, "$.barberoNombre"));
        assertEquals("2026-12-26T09:00", ApiPruebaSoporte.json(creadoLeo, "$.inicio"));
        assertEquals("2026-12-26T11:30", ApiPruebaSoporte.json(creadoLeo, "$.fin"));
        assertEquals("Cita médica", ApiPruebaSoporte.json(creadoLeo, "$.motivo"));
        assertEquals("2026-12-26 14:00:00", fechaHoraBd(idLeo, "inicio"));
        assertEquals("2026-12-26 16:30:00", fechaHoraBd(idLeo, "fin"));

        // 3) Un bloqueo anterior de Dani para comprobar el orden por inicio ascendente.
        MvcResult creadoDani = ApiPruebaSoporte.postConSesion(mockMvc, RUTA, """
                {"barberoId":%d,"inicio":"2026-12-20T12:00","fin":"2026-12-20T13:00","motivo":"Descanso"}
                """.formatted(dani.getId()), sesion);
        assertEquals(201, estado(creadoDani), cuerpo(creadoDani));
        long idDani = ((Number) ApiPruebaSoporte.jsonCrudo(creadoDani, "$.id")).longValue();

        // GET: ordenados por inicio (Dani 20 dic → negocio 24 dic → Leo 26 dic) y en hora local.
        mockMvc.perform(get(RUTA).session(sesion.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].id").value(idDani))
                .andExpect(jsonPath("$[0].barberoId").value(dani.getId()))
                .andExpect(jsonPath("$[0].barberoNombre").value("Dani"))
                .andExpect(jsonPath("$[0].inicio").value("2026-12-20T12:00"))
                .andExpect(jsonPath("$[0].fin").value("2026-12-20T13:00"))
                .andExpect(jsonPath("$[0].motivo").value("Descanso"))
                .andExpect(jsonPath("$[1].id").value(idNegocio))
                .andExpect(jsonPath("$[1].barberoId").value(nullValue()))
                .andExpect(jsonPath("$[1].barberoNombre").value(nullValue()))
                .andExpect(jsonPath("$[1].inicio").value("2026-12-24T10:00"))
                .andExpect(jsonPath("$[1].fin").value("2026-12-24T21:00"))
                .andExpect(jsonPath("$[2].id").value(idLeo))
                .andExpect(jsonPath("$[2].barberoId").value(leo.getId()))
                .andExpect(jsonPath("$[2].barberoNombre").value("Leo"))
                .andExpect(jsonPath("$[2].inicio").value("2026-12-26T09:00"))
                .andExpect(jsonPath("$[2].fin").value("2026-12-26T11:30"));

        // 4) DELETE: 204, desaparece; repetir → 404.
        MvcResult borrado = ApiPruebaSoporte.deleteConSesion(mockMvc, RUTA + "/" + idNegocio, sesion);
        assertEquals(204, estado(borrado));
        assertEquals(2, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM bloqueo", Integer.class));
        mockMvc.perform(get(RUTA).session(sesion.sesion()))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(idDani))
                .andExpect(jsonPath("$[1].id").value(idLeo));

        MvcResult borrarOtraVez = ApiPruebaSoporte.deleteConSesion(mockMvc, RUTA + "/" + idNegocio, sesion);
        assertEquals(404, estado(borrarOtraVez));
        assertEquals("Bloqueo no encontrado", ApiPruebaSoporte.json(borrarOtraVez, "$.mensaje"));
    }

    @Test
    void conversionUsaLaZonaHorariaDelNegocio() throws Exception {
        // Negocio en Europa/Madrid (UTC+1 en diciembre): 10:00 local = 09:00 UTC.
        Negocio negocio = guardarNegocio("madrid", "Barbería Madrid");
        negocio.setZonaHoraria("Europe/Madrid");
        negocioRepository.saveAndFlush(negocio);
        guardarAdmin(negocio, "admin@madrid.pe", "Madrid2026!", "Admin Madrid", RolUsuario.DUENO, true);
        SesionPrueba sesion = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@madrid.pe", "Madrid2026!");

        MvcResult creado = ApiPruebaSoporte.postConSesion(mockMvc, RUTA, """
                {"barberoId":null,"inicio":"2026-12-24T10:00","fin":"2026-12-24T12:00","motivo":"Feriado"}
                """, sesion);
        assertEquals(201, estado(creado), cuerpo(creado));
        long id = ((Number) ApiPruebaSoporte.jsonCrudo(creado, "$.id")).longValue();
        assertEquals("2026-12-24T10:00", ApiPruebaSoporte.json(creado, "$.inicio"));
        assertEquals("2026-12-24 09:00:00", fechaHoraBd(id, "inicio"));
        assertEquals("2026-12-24 11:00:00", fechaHoraBd(id, "fin"));

        mockMvc.perform(get(RUTA).session(sesion.sesion()))
                .andExpect(jsonPath("$[0].inicio").value("2026-12-24T10:00"))
                .andExpect(jsonPath("$[0].fin").value("2026-12-24T12:00"));
    }

    @Test
    void validacionesDeBloqueo() throws Exception {
        Negocio negocioA = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocioA);
        Barbero leo = guardarBarbero(negocioA, "Leo");
        Negocio negocioB = guardarNegocio("otra", "Otra Barbería");
        guardarAdmin(negocioB, "admin@otra.pe", "OtraClave2026!", "Admin B", RolUsuario.DUENO, true);
        Barbero santi = guardarBarbero(negocioB, "Santi");
        SesionPrueba sesion = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");

        // Body vacío: errores por campo (barberoId es opcional: null = todo el negocio).
        MvcResult vacio = ApiPruebaSoporte.postConSesion(mockMvc, RUTA, "{}", sesion);
        assertEquals(400, estado(vacio));
        assertEquals("Datos inválidos", ApiPruebaSoporte.json(vacio, "$.mensaje"));
        for (String campo : new String[] {"inicio", "fin", "motivo"}) {
            assertTrue(ApiPruebaSoporte.jsonCrudo(vacio, "$.errores." + campo) != null,
                    "debe reportar error en " + campo);
        }

        // Motivo en blanco o demasiado largo.
        MvcResult motivoBlanco = ApiPruebaSoporte.postConSesion(mockMvc, RUTA, """
                {"inicio":"2026-12-24T10:00","fin":"2026-12-24T11:00","motivo":"   "}
                """, sesion);
        assertEquals(400, estado(motivoBlanco));
        assertTrue(ApiPruebaSoporte.jsonCrudo(motivoBlanco, "$.errores.motivo") != null);

        MvcResult motivoLargo = ApiPruebaSoporte.postConSesion(mockMvc, RUTA, """
                {"inicio":"2026-12-24T10:00","fin":"2026-12-24T11:00","motivo":"%s"}
                """.formatted("x".repeat(201)), sesion);
        assertEquals(400, estado(motivoLargo));
        assertTrue(ApiPruebaSoporte.jsonCrudo(motivoLargo, "$.errores.motivo") != null);

        // Motivo de exactamente 200 caracteres: válido.
        MvcResult motivo200 = ApiPruebaSoporte.postConSesion(mockMvc, RUTA, """
                {"inicio":"2026-12-24T10:00","fin":"2026-12-24T11:00","motivo":"%s"}
                """.formatted("x".repeat(200)), sesion);
        assertEquals(201, estado(motivo200), cuerpo(motivo200));
        long id200 = ((Number) ApiPruebaSoporte.jsonCrudo(motivo200, "$.id")).longValue();
        assertEquals(204, estado(ApiPruebaSoporte.deleteConSesion(mockMvc, RUTA + "/" + id200, sesion)));

        // inicio == fin e inicio > fin: 400 con mensaje claro.
        MvcResult iguales = ApiPruebaSoporte.postConSesion(mockMvc, RUTA, """
                {"inicio":"2026-12-24T10:00","fin":"2026-12-24T10:00","motivo":"X"}
                """, sesion);
        assertEquals(400, estado(iguales));
        assertTrue(ApiPruebaSoporte.json(iguales, "$.mensaje").toLowerCase().contains("anterior"));

        MvcResult invertido = ApiPruebaSoporte.postConSesion(mockMvc, RUTA, """
                {"inicio":"2026-12-24T12:00","fin":"2026-12-24T10:00","motivo":"X"}
                """, sesion);
        assertEquals(400, estado(invertido));
        assertTrue(ApiPruebaSoporte.json(invertido, "$.mensaje").toLowerCase().contains("anterior"));

        // Barbero inexistente o de otro negocio: 404 "Barbero no encontrado" y no se crea nada.
        MvcResult barberoInexistente = ApiPruebaSoporte.postConSesion(mockMvc, RUTA, """
                {"barberoId":999999,"inicio":"2026-12-24T10:00","fin":"2026-12-24T11:00","motivo":"X"}
                """, sesion);
        assertEquals(404, estado(barberoInexistente));
        assertEquals("Barbero no encontrado", ApiPruebaSoporte.json(barberoInexistente, "$.mensaje"));

        MvcResult barberoAjeno = ApiPruebaSoporte.postConSesion(mockMvc, RUTA, """
                {"barberoId":%d,"inicio":"2026-12-24T10:00","fin":"2026-12-24T11:00","motivo":"X"}
                """.formatted(santi.getId()), sesion);
        assertEquals(404, estado(barberoAjeno));
        assertEquals("Barbero no encontrado", ApiPruebaSoporte.json(barberoAjeno, "$.mensaje"));

        // Fecha con formato inválido o JSON ilegible: 400.
        MvcResult fechaMala = ApiPruebaSoporte.postConSesion(mockMvc, RUTA, """
                {"inicio":"24/12/2026 10:00","fin":"2026-12-24T11:00","motivo":"X"}
                """, sesion);
        assertEquals(400, estado(fechaMala));
        assertEquals("Solicitud inválida", ApiPruebaSoporte.json(fechaMala, "$.mensaje"));

        MvcResult malJson = ApiPruebaSoporte.postConSesion(mockMvc, RUTA, "{", sesion);
        assertEquals(400, estado(malJson));
        assertEquals("Solicitud inválida", ApiPruebaSoporte.json(malJson, "$.mensaje"));

        // Ningún intento inválido creó bloqueos; el barbero de A sigue pudiendo crear el suyo.
        assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM bloqueo", Integer.class));
        MvcResult valido = ApiPruebaSoporte.postConSesion(mockMvc, RUTA, """
                {"barberoId":%d,"inicio":"2026-12-24T10:00","fin":"2026-12-24T11:00","motivo":"Vacaciones"}
                """.formatted(leo.getId()), sesion);
        assertEquals(201, estado(valido), cuerpo(valido));
        assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM bloqueo", Integer.class));
    }

    @Test
    void bloqueosExigenDuenoCsrfYAislanEntreNegocios() throws Exception {
        Negocio negocioA = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocioA);
        Barbero leo = guardarBarbero(negocioA, "Leo");
        guardarUsuarioBarbero(negocioA, leo, "leo@brooklyn.pe", "Barbero2026!", true);

        Negocio negocioB = guardarNegocio("otra", "Otra Barbería");
        guardarAdmin(negocioB, "admin@otra.pe", "OtraClave2026!", "Admin B", RolUsuario.DUENO, true);
        Barbero santi = guardarBarbero(negocioB, "Santi");

        String body = """
                {"barberoId":null,"inicio":"2026-12-24T10:00","fin":"2026-12-24T11:00","motivo":"Feriado"}
                """;

        // Sin sesión: 401 en GET y también en POST/DELETE con CSRF válido (sin CSRF el filtro
        // CSRF responde 403 antes de evaluar la sesión).
        mockMvc.perform(get(RUTA))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.mensaje").value("No autenticado"));
        Cookie csrf = ApiPruebaSoporte.obtenerCsrf(mockMvc);
        MvcResult postSinSesion = mockMvc.perform(ApiPruebaSoporte.postJson(RUTA, body, csrf))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.mensaje").value("No autenticado"))
                .andReturn();
        assertEquals(401, estado(postSinSesion));
        MvcResult deleteSinSesion = mockMvc.perform(ApiPruebaSoporte.conCsrf(delete(RUTA + "/1"), csrf))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.mensaje").value("No autenticado"))
                .andReturn();
        assertEquals(401, estado(deleteSinSesion));

        // BARBERO: 403 en todo.
        SesionPrueba sesionBarbero = ApiPruebaSoporte.iniciarSesion(mockMvc, "leo@brooklyn.pe", "Barbero2026!");
        mockMvc.perform(get(RUTA).session(sesionBarbero.sesion()))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.mensaje").value("Acceso denegado"));
        MvcResult barberoPost = ApiPruebaSoporte.postConSesion(mockMvc, RUTA, body, sesionBarbero);
        assertEquals(403, estado(barberoPost));
        assertEquals("Acceso denegado", ApiPruebaSoporte.json(barberoPost, "$.mensaje"));
        assertEquals(403, estado(ApiPruebaSoporte.deleteConSesion(mockMvc, RUTA + "/1", sesionBarbero)));

        // Dueño de A sin CSRF: 403 y nada creado.
        SesionPrueba sesionA = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");
        MvcResult sinCsrf = mockMvc.perform(post(RUTA)
                        .session(sesionA.sesion())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.mensaje").value("Token CSRF inválido o ausente"))
                .andReturn();
        assertEquals(403, estado(sinCsrf));
        assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM bloqueo", Integer.class));

        // A crea un bloqueo de negocio y uno de Leo.
        MvcResult bloqueoA = ApiPruebaSoporte.postConSesion(mockMvc, RUTA, body, sesionA);
        assertEquals(201, estado(bloqueoA), cuerpo(bloqueoA));
        long idBloqueoA = ((Number) ApiPruebaSoporte.jsonCrudo(bloqueoA, "$.id")).longValue();
        MvcResult bloqueoLeo = ApiPruebaSoporte.postConSesion(mockMvc, RUTA, """
                {"barberoId":%d,"inicio":"2026-12-25T09:00","fin":"2026-12-25T10:00","motivo":"Cita"}
                """.formatted(leo.getId()), sesionA);
        assertEquals(201, estado(bloqueoLeo), cuerpo(bloqueoLeo));

        // B no ve los bloqueos de A; no puede borrar el de A (404) ni crear con un barbero de A (404).
        SesionPrueba sesionB = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@otra.pe", "OtraClave2026!");
        mockMvc.perform(get(RUTA).session(sesionB.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        MvcResult borrarAjeno = ApiPruebaSoporte.deleteConSesion(mockMvc, RUTA + "/" + idBloqueoA, sesionB);
        assertEquals(404, estado(borrarAjeno));
        assertEquals("Bloqueo no encontrado", ApiPruebaSoporte.json(borrarAjeno, "$.mensaje"));

        MvcResult barberoAjeno = ApiPruebaSoporte.postConSesion(mockMvc, RUTA, """
                {"barberoId":%d,"inicio":"2026-12-25T09:00","fin":"2026-12-25T10:00","motivo":"Cita"}
                """.formatted(leo.getId()), sesionB);
        assertEquals(404, estado(barberoAjeno));
        assertEquals("Barbero no encontrado", ApiPruebaSoporte.json(barberoAjeno, "$.mensaje"));

        // B crea su propio bloqueo (con su barbero) y A sigue viendo solo los suyos.
        MvcResult bloqueoB = ApiPruebaSoporte.postConSesion(mockMvc, RUTA, """
                {"barberoId":%d,"inicio":"2026-12-24T10:00","fin":"2026-12-24T11:00","motivo":"Propio"}
                """.formatted(santi.getId()), sesionB);
        assertEquals(201, estado(bloqueoB), cuerpo(bloqueoB));
        assertEquals("Santi", ApiPruebaSoporte.json(bloqueoB, "$.barberoNombre"));

        mockMvc.perform(get(RUTA).session(sesionA.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].motivo").value("Feriado"))
                .andExpect(jsonPath("$[1].motivo").value("Cita"));
        mockMvc.perform(get(RUTA).session(sesionB.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].motivo").value("Propio"));

        // 3 bloqueos en total; el de A sigue existiendo tras el intento de borrado de B.
        assertEquals(3, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM bloqueo", Integer.class));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM bloqueo WHERE id = ?", Integer.class, idBloqueoA));
    }

    private String fechaHoraBd(long id, String columna) {
        if (!"inicio".equals(columna) && !"fin".equals(columna)) {
            throw new IllegalArgumentException("columna no permitida");
        }
        return jdbcTemplate.queryForObject(
                "SELECT DATE_FORMAT(" + columna + ", '%Y-%m-%d %H:%i:%s') FROM bloqueo WHERE id = ?",
                String.class,
                id);
    }

    private static int estado(MvcResult resultado) {
        return resultado.getResponse().getStatus();
    }

    private static String cuerpo(MvcResult resultado) throws Exception {
        return ApiPruebaSoporte.cuerpo(resultado);
    }
}
