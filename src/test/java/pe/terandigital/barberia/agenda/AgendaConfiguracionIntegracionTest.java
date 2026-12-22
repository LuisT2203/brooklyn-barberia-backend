package pe.terandigital.barberia.agenda;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

/**
 * GET/PUT /api/admin/agenda/configuracion: defaults, rangos, granularidad 15/30/60, persistencia,
 * permisos y aislamiento por negocio.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AgendaConfiguracionIntegracionTest extends BaseIntegracionTest {

    private static final String RUTA = "/api/admin/agenda/configuracion";

    @Autowired
    private MockMvc mockMvc;

    private static String cuerpo(
            boolean agendaPublica,
            int retencion,
            int granularidad,
            int antelacion,
            int horizonte,
            int ventana,
            int maxCitas,
            int umbral,
            int cooldown) {
        return """
                {"agendaPublicaActiva":%s,"retencionMin":%d,"granularidadMin":%d,
                 "antelacionMinimaMin":%d,"horizonteDias":%d,"ventanaCancelacionMin":%d,
                 "maxCitasActivasTelefono":%d,"umbralNoShows":%d,"resenaCooldownDias":%d}
                """.formatted(agendaPublica, retencion, granularidad, antelacion, horizonte,
                ventana, maxCitas, umbral, cooldown);
    }

    @Test
    void getDevuelveDefaultsYputGuardaYRelee() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocio);
        SesionPrueba sesion = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");

        // Defaults del negocio recién creado (los mismos del seed y de la migración V3).
        mockMvc.perform(get(RUTA).session(sesion.sesion()))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.agendaPublicaActiva").value(true))
                .andExpect(jsonPath("$.retencionMin").value(15))
                .andExpect(jsonPath("$.granularidadMin").value(30))
                .andExpect(jsonPath("$.antelacionMinimaMin").value(60))
                .andExpect(jsonPath("$.horizonteDias").value(30))
                .andExpect(jsonPath("$.ventanaCancelacionMin").value(120))
                .andExpect(jsonPath("$.maxCitasActivasTelefono").value(1))
                .andExpect(jsonPath("$.umbralNoShows").value(2))
                .andExpect(jsonPath("$.resenaCooldownDias").value(60));

        // Cambiar granularidad a 60 y el resto de parámetros: 200 con el estado guardado.
        MvcResult guardado = ApiPruebaSoporte.putConSesion(
                mockMvc, RUTA, cuerpo(false, 20, 60, 90, 45, 180, 2, 3, 30), sesion);
        assertEquals(200, estado(guardado), cuerpo(guardado));
        assertEquals(Boolean.FALSE, ApiPruebaSoporte.jsonCrudo(guardado, "$.agendaPublicaActiva"));
        assertEquals(20, ((Number) ApiPruebaSoporte.jsonCrudo(guardado, "$.retencionMin")).intValue());
        assertEquals(60, ((Number) ApiPruebaSoporte.jsonCrudo(guardado, "$.granularidadMin")).intValue());
        assertEquals(90, ((Number) ApiPruebaSoporte.jsonCrudo(guardado, "$.antelacionMinimaMin")).intValue());
        assertEquals(45, ((Number) ApiPruebaSoporte.jsonCrudo(guardado, "$.horizonteDias")).intValue());
        assertEquals(180, ((Number) ApiPruebaSoporte.jsonCrudo(guardado, "$.ventanaCancelacionMin")).intValue());
        assertEquals(2, ((Number) ApiPruebaSoporte.jsonCrudo(guardado, "$.maxCitasActivasTelefono")).intValue());
        assertEquals(3, ((Number) ApiPruebaSoporte.jsonCrudo(guardado, "$.umbralNoShows")).intValue());
        assertEquals(30, ((Number) ApiPruebaSoporte.jsonCrudo(guardado, "$.resenaCooldownDias")).intValue());

        // Persistió en la base y en el GET posterior.
        Negocio enBd = negocioRepository.findById(negocio.getId()).orElseThrow();
        assertFalse(enBd.isAgendaPublicaActiva());
        assertEquals(20, enBd.getRetencionMin());
        assertEquals(60, enBd.getGranularidadMin());
        assertEquals(90, enBd.getAntelacionMinimaMin());
        assertEquals(45, enBd.getHorizonteDias());
        assertEquals(180, enBd.getVentanaCancelacionMin());
        assertEquals(2, enBd.getMaxCitasActivasTelefono());
        assertEquals(3, enBd.getUmbralNoShows());
        assertEquals(30, enBd.getResenaCooldownDias());

        mockMvc.perform(get(RUTA).session(sesion.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.agendaPublicaActiva").value(false))
                .andExpect(jsonPath("$.retencionMin").value(20))
                .andExpect(jsonPath("$.granularidadMin").value(60))
                .andExpect(jsonPath("$.antelacionMinimaMin").value(90))
                .andExpect(jsonPath("$.horizonteDias").value(45))
                .andExpect(jsonPath("$.ventanaCancelacionMin").value(180))
                .andExpect(jsonPath("$.maxCitasActivasTelefono").value(2))
                .andExpect(jsonPath("$.umbralNoShows").value(3))
                .andExpect(jsonPath("$.resenaCooldownDias").value(30));

        // 15 y 30 también son válidos (y los límites de cada rango se aceptan).
        for (int granularidad : new int[] {15, 30, 60}) {
            MvcResult ok = ApiPruebaSoporte.putConSesion(
                    mockMvc, RUTA, cuerpo(true, 1, granularidad, 0, 1, 0, 1, 1, 0), sesion);
            assertEquals(200, estado(ok), cuerpo(ok));
            assertEquals(granularidad,
                    ((Number) ApiPruebaSoporte.jsonCrudo(ok, "$.granularidadMin")).intValue());
        }
        MvcResult maximos = ApiPruebaSoporte.putConSesion(
                mockMvc, RUTA, cuerpo(true, 120, 30, 1440, 365, 10080, 10, 20, 365), sesion);
        assertEquals(200, estado(maximos), cuerpo(maximos));
        assertEquals(120, ((Number) ApiPruebaSoporte.jsonCrudo(maximos, "$.retencionMin")).intValue());
        assertEquals(10080, ((Number) ApiPruebaSoporte.jsonCrudo(maximos, "$.ventanaCancelacionMin")).intValue());
        assertEquals(10, ((Number) ApiPruebaSoporte.jsonCrudo(maximos, "$.maxCitasActivasTelefono")).intValue());
    }

    @Test
    void rechazaGranularidadInvalidaYRangosFueraDeLimite() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocio);
        SesionPrueba sesion = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");

        // Granularidad 20 (y otras fuera de {15,30,60}): 400 con error por campo.
        for (int granularidad : new int[] {20, 45, 0, -15}) {
            MvcResult malo = ApiPruebaSoporte.putConSesion(
                    mockMvc, RUTA, cuerpo(true, 15, granularidad, 60, 30, 120, 1, 2, 60), sesion);
            assertEquals(400, estado(malo), "granularidad " + granularidad);
            assertEquals("Datos inválidos", ApiPruebaSoporte.json(malo, "$.mensaje"));
            assertTrue(ApiPruebaSoporte.jsonCrudo(malo, "$.errores.granularidadMin") != null,
                    "debe reportar errores.granularidadMin para " + granularidad);
        }

        // Body vacío: los 9 campos obligatorios se reportan.
        MvcResult vacio = ApiPruebaSoporte.putConSesion(mockMvc, RUTA, "{}", sesion);
        assertEquals(400, estado(vacio));
        assertEquals("Datos inválidos", ApiPruebaSoporte.json(vacio, "$.mensaje"));
        for (String campo : new String[] {
                "agendaPublicaActiva", "retencionMin", "granularidadMin", "antelacionMinimaMin",
                "horizonteDias", "ventanaCancelacionMin", "maxCitasActivasTelefono",
                "umbralNoShows", "resenaCooldownDias"}) {
            assertTrue(ApiPruebaSoporte.jsonCrudo(vacio, "$.errores." + campo) != null,
                    "debe reportar error en " + campo);
        }

        // Cada rango por debajo y por encima.
        Object[][] casos = {
                {"retencionMin", cuerpo(true, 0, 30, 60, 30, 120, 1, 2, 60)},
                {"retencionMin", cuerpo(true, 121, 30, 60, 30, 120, 1, 2, 60)},
                {"antelacionMinimaMin", cuerpo(true, 15, 30, -1, 30, 120, 1, 2, 60)},
                {"antelacionMinimaMin", cuerpo(true, 15, 30, 1441, 30, 120, 1, 2, 60)},
                {"horizonteDias", cuerpo(true, 15, 30, 60, 0, 120, 1, 2, 60)},
                {"horizonteDias", cuerpo(true, 15, 30, 60, 366, 120, 1, 2, 60)},
                {"ventanaCancelacionMin", cuerpo(true, 15, 30, 60, 30, -1, 1, 2, 60)},
                {"ventanaCancelacionMin", cuerpo(true, 15, 30, 60, 30, 10081, 1, 2, 60)},
                {"maxCitasActivasTelefono", cuerpo(true, 15, 30, 60, 30, 120, 0, 2, 60)},
                {"maxCitasActivasTelefono", cuerpo(true, 15, 30, 60, 30, 120, 11, 2, 60)},
                {"umbralNoShows", cuerpo(true, 15, 30, 60, 30, 120, 1, 0, 60)},
                {"umbralNoShows", cuerpo(true, 15, 30, 60, 30, 120, 1, 21, 60)},
                {"resenaCooldownDias", cuerpo(true, 15, 30, 60, 30, 120, 1, 2, -1)},
                {"resenaCooldownDias", cuerpo(true, 15, 30, 60, 30, 120, 1, 2, 366)},
        };
        for (Object[] caso : casos) {
            String campo = (String) caso[0];
            String json = (String) caso[1];
            MvcResult malo = ApiPruebaSoporte.putConSesion(mockMvc, RUTA, json, sesion);
            assertEquals(400, estado(malo), "caso " + campo + ": " + cuerpo(malo));
            assertTrue(ApiPruebaSoporte.jsonCrudo(malo, "$.errores." + campo) != null,
                    "debe reportar error en " + campo);
        }

        // JSON ilegible: 400.
        MvcResult malJson = ApiPruebaSoporte.putConSesion(mockMvc, RUTA, "{", sesion);
        assertEquals(400, estado(malJson));
        assertEquals("Solicitud inválida", ApiPruebaSoporte.json(malJson, "$.mensaje"));

        // Ningún intento inválido cambió la configuración guardada.
        Negocio enBd = negocioRepository.findById(negocio.getId()).orElseThrow();
        assertEquals(30, enBd.getGranularidadMin());
        assertEquals(15, enBd.getRetencionMin());
        assertTrue(enBd.isAgendaPublicaActiva());
    }

    @Test
    void exigeDuenoCsrfYSesion() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocio);
        Barbero leo = guardarBarbero(negocio, "Leo");
        guardarUsuarioBarbero(negocio, leo, "leo@brooklyn.pe", "Barbero2026!", true);
        String valido = cuerpo(false, 20, 60, 90, 45, 180, 2, 3, 30);

        // Sin sesión: 401 JSON. (Una mutación sin CSRF la corta antes el filtro CSRF con 403;
        // con CSRF válido pero sin sesión corresponde 401.)
        mockMvc.perform(get(RUTA))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.mensaje").value("No autenticado"));
        MvcResult sinCsrfNiSesion = mockMvc.perform(put(RUTA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(valido))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.mensaje").value("Token CSRF inválido o ausente"))
                .andReturn();
        assertEquals(403, estado(sinCsrfNiSesion));
        Cookie csrf = ApiPruebaSoporte.obtenerCsrf(mockMvc);
        MvcResult sinSesionPut = mockMvc.perform(ApiPruebaSoporte.putJson(RUTA, valido, csrf))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.mensaje").value("No autenticado"))
                .andReturn();
        assertEquals(401, estado(sinSesionPut));

        // BARBERO: 403 JSON en GET y PUT.
        SesionPrueba sesionBarbero = ApiPruebaSoporte.iniciarSesion(mockMvc, "leo@brooklyn.pe", "Barbero2026!");
        mockMvc.perform(get(RUTA).session(sesionBarbero.sesion()))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.mensaje").value("Acceso denegado"));
        MvcResult barberoPut = ApiPruebaSoporte.putConSesion(mockMvc, RUTA, valido, sesionBarbero);
        assertEquals(403, estado(barberoPut));
        assertEquals("Acceso denegado", ApiPruebaSoporte.json(barberoPut, "$.mensaje"));

        // Dueño sin CSRF: 403 y no cambia nada.
        SesionPrueba sesionDueno = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");
        MvcResult sinCsrf = mockMvc.perform(put(RUTA)
                        .session(sesionDueno.sesion())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(valido))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.mensaje").value("Token CSRF inválido o ausente"))
                .andReturn();
        assertEquals(403, estado(sinCsrf));
        assertEquals(30, negocioRepository.findById(negocio.getId()).orElseThrow().getGranularidadMin());
        assertTrue(negocioRepository.findById(negocio.getId()).orElseThrow().isAgendaPublicaActiva());
    }

    @Test
    void cadaNegocioTieneSuPropiaConfiguracion() throws Exception {
        Negocio negocioA = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocioA);
        Negocio negocioB = guardarNegocio("otra", "Otra Barbería");
        guardarAdmin(negocioB, "admin@otra.pe", "OtraClave2026!", "Admin B", RolUsuario.DUENO, true);

        SesionPrueba sesionA = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");
        SesionPrueba sesionB = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@otra.pe", "OtraClave2026!");

        // A cambia su agenda (60 min); B sigue con los defaults.
        MvcResult enA = ApiPruebaSoporte.putConSesion(
                mockMvc, RUTA, cuerpo(false, 25, 60, 120, 15, 240, 3, 4, 90), sesionA);
        assertEquals(200, estado(enA), cuerpo(enA));

        mockMvc.perform(get(RUTA).session(sesionB.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.agendaPublicaActiva").value(true))
                .andExpect(jsonPath("$.granularidadMin").value(30))
                .andExpect(jsonPath("$.retencionMin").value(15))
                .andExpect(jsonPath("$.horizonteDias").value(30));

        // B cambia la suya (15 min) y A conserva la de A.
        MvcResult enB = ApiPruebaSoporte.putConSesion(
                mockMvc, RUTA, cuerpo(true, 10, 15, 30, 7, 60, 1, 2, 10), sesionB);
        assertEquals(200, estado(enB), cuerpo(enB));

        mockMvc.perform(get(RUTA).session(sesionA.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.agendaPublicaActiva").value(false))
                .andExpect(jsonPath("$.granularidadMin").value(60))
                .andExpect(jsonPath("$.retencionMin").value(25))
                .andExpect(jsonPath("$.horizonteDias").value(15));
        assertEquals(60, negocioRepository.findById(negocioA.getId()).orElseThrow().getGranularidadMin());
        assertEquals(15, negocioRepository.findById(negocioB.getId()).orElseThrow().getGranularidadMin());
    }

    private static int estado(MvcResult resultado) {
        return resultado.getResponse().getStatus();
    }

    private static String cuerpo(MvcResult resultado) throws Exception {
        return ApiPruebaSoporte.cuerpo(resultado);
    }
}
