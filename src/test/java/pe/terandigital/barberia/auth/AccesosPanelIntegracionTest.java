package pe.terandigital.barberia.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.model.Usuario;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.BaseIntegracionTest;
import pe.terandigital.barberia.soporte.RelojMutableConfig;

/**
 * Auditor�a de inicios de sesi�n: cada login exitoso queda en auditor�a, el due�o puede ver
 * los �ltimos 50 accesos y un barbero no puede consultar esa lista. Los fallos no auditan.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(RelojMutableConfig.class)
class AccesosPanelIntegracionTest extends BaseIntegracionTest {

    @Autowired
    private MockMvc mockMvc;

    private MvcResult login(String correo, String clave, Cookie csrf, String ip) throws Exception {
        return mockMvc.perform(
                        ApiPruebaSoporte.postJson(
                                        "/api/admin/auth/login",
                                        ApiPruebaSoporte.cuerpoLogin(correo, clave),
                                        csrf)
                                .with(request -> {
                                    request.setRemoteAddr(ip);
                                    return request;
                                }))
                .andReturn();
    }

    @Test
    void registraLoginsExitososYElDuenoVeAccesosRecientesConIp() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barber�a 2.0");
        Usuario admin = guardarAdminDemo(negocio);
        Barbero leo = guardarBarbero(negocio, "Leo", true, 1);
        Usuario usuarioLeo = guardarUsuarioBarbero(negocio, leo, "leo@brooklyn.pe", "Barbero2026!", true);

        Cookie csrfAdmin = ApiPruebaSoporte.obtenerCsrf(mockMvc);
        MvcResult loginAdmin = login("admin@brooklyn.pe", "Brooklyn2026!", csrfAdmin, "10.0.0.1");
        assertEquals(200, ApiPruebaSoporte.estado(loginAdmin), ApiPruebaSoporte.cuerpo(loginAdmin));
        MockHttpSession sesionAdmin = (MockHttpSession) loginAdmin.getRequest().getSession(false);
        assertNotNull(sesionAdmin);

        Cookie csrfBarbero = ApiPruebaSoporte.obtenerCsrf(mockMvc);
        MvcResult loginBarbero = login("leo@brooklyn.pe", "Barbero2026!", csrfBarbero, "10.0.0.2");
        assertEquals(200, ApiPruebaSoporte.estado(loginBarbero), ApiPruebaSoporte.cuerpo(loginBarbero));
        MockHttpSession sesionBarbero = (MockHttpSession) loginBarbero.getRequest().getSession(false);
        assertNotNull(sesionBarbero);

        // Un login fallido no crea auditor�a.
        Cookie csrfMalo = ApiPruebaSoporte.obtenerCsrf(mockMvc);
        assertEquals(401, ApiPruebaSoporte.estado(
                login("admin@brooklyn.pe", "ClaveIncorrecta1!", csrfMalo, "10.0.0.3")));
        assertEquals(2, auditoriaRepository.findAll().size());

        MvcResult lista = mockMvc.perform(get("/api/admin/auth/accesos").session(sesionAdmin))
                .andExpect(status().isOk())
                .andReturn();
        String cuerpo = ApiPruebaSoporte.cuerpo(lista);
        assertFalse(cuerpo.contains("contrasena"));
        assertFalse(cuerpo.contains("$2a$"));
        assertFalse(cuerpo.contains("$2b$"));
        assertEquals(2, ((List<?>) ApiPruebaSoporte.jsonCrudo(lista, "$")).size());
        assertEquals("leo@brooklyn.pe", ApiPruebaSoporte.json(lista, "$[0].correo"));
        assertEquals("BARBERO", ApiPruebaSoporte.json(lista, "$[0].rol"));
        assertEquals("10.0.0.2", ApiPruebaSoporte.json(lista, "$[0].ip"));
        assertEquals("2026-12-21T10:10", ApiPruebaSoporte.json(lista, "$[0].fecha"));
        assertEquals("admin@brooklyn.pe", ApiPruebaSoporte.json(lista, "$[1].correo"));
        assertEquals("DUENO", ApiPruebaSoporte.json(lista, "$[1].rol"));
        assertEquals("10.0.0.1", ApiPruebaSoporte.json(lista, "$[1].ip"));
        assertTrue(admin.getId() > 0 && usuarioLeo.getId() > 0);

        // Un barbero autenticado no puede ver la lista de accesos del due�o.
        mockMvc.perform(get("/api/admin/auth/accesos").session(sesionBarbero))
                .andExpect(status().isForbidden());
    }
}
