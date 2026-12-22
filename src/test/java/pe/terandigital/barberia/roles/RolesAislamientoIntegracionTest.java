package pe.terandigital.barberia.roles;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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

import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.model.Servicio;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte.SesionPrueba;
import pe.terandigital.barberia.soporte.BaseIntegracionTest;
import pe.terandigital.barberia.model.RolUsuario;
import pe.terandigital.barberia.model.Usuario;

@SpringBootTest
@AutoConfigureMockMvc
class RolesAislamientoIntegracionTest extends BaseIntegracionTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void matrizDeAccesoSinSesionBarberoYDueno() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocio);
        Barbero leo = guardarBarbero(negocio, "Leo", true, 1);
        guardarUsuarioBarbero(negocio, leo, "leo@brooklyn.pe", "Barbero2026!", true);
        Servicio servicio = guardarServicio(negocio, "Corte clásico", "25.00", 30, 1, true);

        // --- Sin sesión: 401 JSON en todo lo protegido; el catálogo público responde 404 por slug, no 401.
        for (String ruta : new String[] {
                "/api/admin/servicios", "/api/admin/barberos", "/api/admin/negocio",
                "/api/admin/auth/me", "/api/barbero/perfil"}) {
            mockMvc.perform(get(ruta))
                    .andExpect(status().isUnauthorized())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andExpect(jsonPath("$.mensaje").value("No autenticado"));
        }
        mockMvc.perform(get("/api/publico/b/no-existe/catalogo"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.mensaje").value("Negocio no encontrado"));

        // --- Sesión BARBERO.
        SesionPrueba sesionBarbero = ApiPruebaSoporte.iniciarSesion(mockMvc, "leo@brooklyn.pe", "Barbero2026!");

        mockMvc.perform(get("/api/barbero/perfil").session(sesionBarbero.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(leo.getId()))
                .andExpect(jsonPath("$.nombre").value("Leo"))
                .andExpect(jsonPath("$.correo").value("leo@brooklyn.pe"))
                .andExpect(jsonPath("$.negocio.id").value(negocio.getId()))
                .andExpect(jsonPath("$.negocio.slug").value("brooklyn"))
                .andExpect(jsonPath("$.contrasenaHash").doesNotExist());

        // Aunque intente forzar otro barbero/negocio por query o header, el perfil sale de la sesión.
        MvcResult perfilForzado = mockMvc.perform(get("/api/barbero/perfil")
                        .session(sesionBarbero.sesion())
                        .param("barberoId", "999999")
                        .param("negocioId", "999999")
                        .header("X-Barbero-Id", "999999"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(leo.getId()))
                .andExpect(jsonPath("$.negocio.id").value(negocio.getId()))
                .andReturn();
        assertEquals(200, perfilForzado.getResponse().getStatus());

        mockMvc.perform(get("/api/admin/auth/me").session(sesionBarbero.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usuario.rol").value("BARBERO"))
                .andExpect(jsonPath("$.usuario.barberoId").value(leo.getId()))
                .andExpect(jsonPath("$.usuario.barberoNombre").value("Leo"));

        // Endpoints del dueño: 403 JSON, tanto lecturas como escrituras (aunque el CSRF sea válido).
        for (String ruta : new String[] {"/api/admin/servicios", "/api/admin/barberos", "/api/admin/negocio"}) {
            mockMvc.perform(get(ruta).session(sesionBarbero.sesion()))
                    .andExpect(status().isForbidden())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andExpect(jsonPath("$.mensaje").value("Acceso denegado"));
        }

        MvcResult crearServicio = ApiPruebaSoporte.postConSesion(mockMvc, "/api/admin/servicios", """
                {"nombre":"Hackeo","precio":1,"duracionMin":30,"activo":true,"orden":1}
                """, sesionBarbero);
        assertEquals(403, crearServicio.getResponse().getStatus());
        assertEquals("Acceso denegado", ApiPruebaSoporte.json(crearServicio, "$.mensaje"));

        MvcResult editarBarbero = ApiPruebaSoporte.putConSesion(mockMvc, "/api/admin/barberos/" + leo.getId(), """
                {"nombre":"Leo","activo":false,"orden":1}
                """, sesionBarbero);
        assertEquals(403, editarBarbero.getResponse().getStatus());
        assertEquals("Acceso denegado", ApiPruebaSoporte.json(editarBarbero, "$.mensaje"));

        MvcResult borrarBarbero = ApiPruebaSoporte.deleteConSesion(
                mockMvc, "/api/admin/barberos/" + leo.getId(), sesionBarbero);
        assertEquals(403, borrarBarbero.getResponse().getStatus());

        MvcResult acceso = ApiPruebaSoporte.putConSesion(
                mockMvc, "/api/admin/barberos/" + leo.getId() + "/acceso", """
                        {"correo":"otro@brooklyn.pe","contrasena":"Barbero2026!"}
                        """, sesionBarbero);
        assertEquals(403, acceso.getResponse().getStatus());
        assertEquals(1, servicioRepository.count());
        assertTrue(barberoRepository.findById(leo.getId()).orElseThrow().isActivo());
        assertEquals("leo@brooklyn.pe", usuarioRepository.findByBarberoId(leo.getId()).orElseThrow().getCorreo());

        // Logout de barbero funciona (con CSRF) y corta el acceso al perfil.
        MvcResult logout = ApiPruebaSoporte.postConSesion(mockMvc, "/api/admin/auth/logout", null, sesionBarbero);
        assertEquals(204, logout.getResponse().getStatus());
        assertTrue(sesionBarbero.sesion().isInvalid());
        mockMvc.perform(get("/api/barbero/perfil").session(sesionBarbero.sesion()))
                .andExpect(status().isUnauthorized());

        // --- Sesión DUENO.
        SesionPrueba sesionDueno = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");
        mockMvc.perform(get("/api/admin/servicios").session(sesionDueno.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));
        mockMvc.perform(get("/api/admin/barberos").session(sesionDueno.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));
        mockMvc.perform(get("/api/admin/negocio").session(sesionDueno.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").value("brooklyn"));
        mockMvc.perform(get("/api/admin/auth/me").session(sesionDueno.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usuario.rol").value("DUENO"));

        // El dueño no puede entrar a los endpoints de barbero.
        mockMvc.perform(get("/api/barbero/perfil").session(sesionDueno.sesion()))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.mensaje").value("Acceso denegado"));

        // Logout del dueño también responde 204.
        MvcResult logoutDueno = ApiPruebaSoporte.postConSesion(
                mockMvc, "/api/admin/auth/logout", null, sesionDueno);
        assertEquals(204, logoutDueno.getResponse().getStatus());
    }

    @Test
    void mutacionesDelDuenoSinCsrfSeRechazan() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocio);
        SesionPrueba sesion = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");

        MvcResult sinCsrf = mockMvc.perform(post("/api/admin/barberos")
                        .session(sesion.sesion())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nombre":"Leo","activo":true,"orden":1}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.mensaje").value("Token CSRF inválido o ausente"))
                .andReturn();
        assertEquals(403, sinCsrf.getResponse().getStatus());

        MvcResult accesoInvalido = mockMvc.perform(put("/api/admin/barberos/1/acceso")
                        .session(sesion.sesion())
                        .cookie(sesion.csrf())
                        .header("X-XSRF-TOKEN", "token-distinto")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"correo":"leo@brooklyn.pe","contrasena":"Barbero2026!"}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.mensaje").value("Token CSRF inválido o ausente"))
                .andReturn();
        assertEquals(403, accesoInvalido.getResponse().getStatus());
        assertEquals(0, barberoRepository.count());
        assertEquals(1, usuarioRepository.count());
    }

    @Test
    void barberoOUsuarioDesactivadoPierdeAccesoAunqueLaSesionSigaViva() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocio);
        Barbero leo = guardarBarbero(negocio, "Leo", true, 1);
        Usuario accesoLeo = guardarUsuarioBarbero(negocio, leo, "leo@brooklyn.pe", "Barbero2026!", true);
        Barbero dani = guardarBarbero(negocio, "Dani", true, 2);
        guardarUsuarioBarbero(negocio, dani, "dani@brooklyn.pe", "Barbero2026!", true);

        SesionPrueba sesionLeo = ApiPruebaSoporte.iniciarSesion(mockMvc, "leo@brooklyn.pe", "Barbero2026!");
        assertEquals(200, mockMvc.perform(get("/api/barbero/perfil").session(sesionLeo.sesion()))
                .andReturn().getResponse().getStatus());

        // 1) Barbero inactivo: la sesión viva deja de servir y el login se rechaza.
        Barbero leoInactivo = barberoRepository.findById(leo.getId()).orElseThrow();
        leoInactivo.setActivo(false);
        barberoRepository.saveAndFlush(leoInactivo);

        mockMvc.perform(get("/api/barbero/perfil").session(sesionLeo.sesion()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.mensaje").value("No autenticado"));
        mockMvc.perform(get("/api/admin/auth/me").session(sesionLeo.sesion()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.mensaje").value("No autenticado"));
        MvcResult loginInactivo = ApiPruebaSoporte.login(mockMvc, "leo@brooklyn.pe", "Barbero2026!",
                ApiPruebaSoporte.obtenerCsrf(mockMvc));
        assertEquals(401, loginInactivo.getResponse().getStatus());
        assertEquals("{\"mensaje\":\"Credenciales inválidas\"}", ApiPruebaSoporte.cuerpo(loginInactivo));

        // El otro barbero y el dueño no se ven afectados.
        assertEquals(200, estadoLogin("dani@brooklyn.pe", "Barbero2026!"));
        assertEquals(200, estadoLogin("admin@brooklyn.pe", "Brooklyn2026!"));

        // 2) Reactivar barbero y desactivar el usuario: misma pérdida de acceso.
        Barbero leoActivo = barberoRepository.findById(leo.getId()).orElseThrow();
        leoActivo.setActivo(true);
        barberoRepository.saveAndFlush(leoActivo);
        Usuario usuarioInactivo = usuarioRepository.findById(accesoLeo.getId()).orElseThrow();
        usuarioInactivo.setActivo(false);
        usuarioRepository.saveAndFlush(usuarioInactivo);

        SesionPrueba sesionNueva = ApiPruebaSoporte.iniciarSesion(mockMvc, "dani@brooklyn.pe", "Barbero2026!");
        mockMvc.perform(get("/api/barbero/perfil").session(sesionNueva.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(dani.getId()));

        MvcResult loginUsuarioInactivo = ApiPruebaSoporte.login(mockMvc, "leo@brooklyn.pe", "Barbero2026!",
                ApiPruebaSoporte.obtenerCsrf(mockMvc));
        assertEquals(401, loginUsuarioInactivo.getResponse().getStatus());
    }

    @Test
    void cadaBarberoVeSoloSuPerfilYSoloElCatalogoPublicoExponeDatosPublicos() throws Exception {
        Negocio negocioA = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocioA);
        Servicio servicioA = guardarServicio(negocioA, "Corte clásico", "25.00", 30, 1, true);
        Barbero leo = guardarBarbero(negocioA, "Leo", true, 1);
        Barbero dani = guardarBarbero(negocioA, "Dani", true, 2);
        guardarUsuarioBarbero(negocioA, leo, "leo@brooklyn.pe", "Barbero2026!", true);
        guardarUsuarioBarbero(negocioA, dani, "dani@brooklyn.pe", "Barbero2026!", true);

        Negocio negocioB = guardarNegocio("otra", "Otra Barbería");
        guardarAdmin(negocioB, "admin@otra.pe", "OtraClave2026!", "Admin B", RolUsuario.DUENO, true);
        Servicio servicioB = guardarServicio(negocioB, "Barba", "20.00", 25, 1, true);
        Barbero santi = guardarBarbero(negocioB, "Santi", true, 1);
        guardarUsuarioBarbero(negocioB, santi, "santi@otra.pe", "Barbero2026!", true);

        SesionPrueba sesionLeo = ApiPruebaSoporte.iniciarSesion(mockMvc, "leo@brooklyn.pe", "Barbero2026!");
        SesionPrueba sesionDani = ApiPruebaSoporte.iniciarSesion(mockMvc, "dani@brooklyn.pe", "Barbero2026!");
        SesionPrueba sesionSanti = ApiPruebaSoporte.iniciarSesion(mockMvc, "santi@otra.pe", "Barbero2026!");

        mockMvc.perform(get("/api/barbero/perfil").session(sesionLeo.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(leo.getId()))
                .andExpect(jsonPath("$.nombre").value("Leo"))
                .andExpect(jsonPath("$.negocio.id").value(negocioA.getId()));
        mockMvc.perform(get("/api/barbero/perfil").session(sesionDani.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(dani.getId()))
                .andExpect(jsonPath("$.nombre").value("Dani"))
                .andExpect(jsonPath("$.negocio.id").value(negocioA.getId()));
        mockMvc.perform(get("/api/barbero/perfil").session(sesionSanti.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(santi.getId()))
                .andExpect(jsonPath("$.nombre").value("Santi"))
                .andExpect(jsonPath("$.negocio.id").value(negocioB.getId()));

        // El catálogo público de A solo trae servicios/barberos de A.
        mockMvc.perform(get("/api/publico/b/brooklyn/catalogo"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.servicios", hasSize(1)))
                .andExpect(jsonPath("$.servicios[0].id").value(servicioA.getId()))
                .andExpect(jsonPath("$.barberos", hasSize(2)))
                .andExpect(jsonPath("$.barberos[0].nombre").value("Leo"))
                .andExpect(jsonPath("$.barberos[1].nombre").value("Dani"));

        mockMvc.perform(get("/api/publico/b/otra/catalogo"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.servicios", hasSize(1)))
                .andExpect(jsonPath("$.servicios[0].id").value(servicioB.getId()))
                .andExpect(jsonPath("$.barberos", hasSize(1)))
                .andExpect(jsonPath("$.barberos[0].nombre").value("Santi"));
    }

    private int estadoLogin(String correo, String contrasena) throws Exception {
        return ApiPruebaSoporte.login(mockMvc, correo, contrasena, ApiPruebaSoporte.obtenerCsrf(mockMvc))
                .getResponse().getStatus();
    }
}
