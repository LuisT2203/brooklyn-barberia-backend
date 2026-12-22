package pe.terandigital.barberia.auth;

import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.soporte.BaseIntegracionTest;
import pe.terandigital.barberia.soporte.MutableClock;
import pe.terandigital.barberia.model.RolUsuario;
import pe.terandigital.barberia.model.Usuario;

@SpringBootTest
@AutoConfigureMockMvc
class AuthIntegracionTest extends BaseIntegracionTest {

    private static final Instant INSTANTE_BASE = Instant.parse("2026-12-20T12:00:00Z");
    private static final String CORREO = "admin@brooklyn.pe";
    private static final String CLAVE = "Brooklyn2026!";
    private static final String CLAVE_MALA = "ClaveIncorrecta1!";
    private static final String MENSAJE_CREDENCIALES = "Credenciales inválidas";
    private static final String MENSAJE_BLOQUEO = "Demasiados intentos. Espera unos minutos.";

    @TestConfiguration(proxyBeanMethods = false)
    static class RelojDePruebaConfig {
        @Bean
        @Primary
        MutableClock relojMutable() {
            return new MutableClock(INSTANTE_BASE);
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MutableClock reloj;

    @BeforeEach
    void reiniciarReloj() {
        reloj.fijar(INSTANTE_BASE);
    }

    // ------------------------------------------------------------------ Login

    @Test
    void loginCorrectoDevuelveSesionSinHashYActualizaUltimoAcceso() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        Usuario admin = guardarAdminDemo(negocio);
        assertNull(admin.getUltimoAccesoEn());

        Cookie csrf = obtenerCsrf();

        MvcResult resultado = mockMvc.perform(postJson("/api/admin/auth/login",
                        cuerpoLogin("  Admin@Brooklyn.PE  ", CLAVE), csrf))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.usuario.id").value(admin.getId()))
                .andExpect(jsonPath("$.usuario.correo").value(CORREO))
                .andExpect(jsonPath("$.usuario.nombre").value("Administrador Brooklyn"))
                .andExpect(jsonPath("$.usuario.rol").value("DUENO"))
                .andExpect(jsonPath("$.usuario.barberoId").value(nullValue()))
                .andExpect(jsonPath("$.usuario.barberoNombre").value(nullValue()))
                .andExpect(jsonPath("$.usuario.contrasenaHash").doesNotExist())
                .andExpect(jsonPath("$.usuario.contrasena_hash").doesNotExist())
                .andExpect(jsonPath("$.negocio.id").value(negocio.getId()))
                .andExpect(jsonPath("$.negocio.slug").value("brooklyn"))
                .andExpect(jsonPath("$.negocio.nombre").value("Brooklyn Barbería 2.0"))
                .andReturn();

        String cuerpo = resultado.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertFalse(cuerpo.contains("contrasena"), "la respuesta nunca debe incluir la contraseña ni su hash");
        assertFalse(cuerpo.contains("$2a$"));
        assertFalse(cuerpo.contains("$2b$"));

        MockHttpSession sesion = (MockHttpSession) resultado.getRequest().getSession(false);
        assertNotNull(sesion, "el login debe crear la sesión HTTP");
        assertFalse(sesion.isInvalid());

        Usuario actualizado = usuarioRepository.findById(admin.getId()).orElseThrow();
        assertEquals(INSTANTE_BASE, actualizado.getUltimoAccesoEn(), "ultimo_acceso_en debe guardarse en UTC");

        mockMvc.perform(get("/api/admin/auth/me").session(sesion))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usuario.id").value(admin.getId()))
                .andExpect(jsonPath("$.usuario.correo").value(CORREO))
                .andExpect(jsonPath("$.usuario.nombre").value("Administrador Brooklyn"))
                .andExpect(jsonPath("$.usuario.rol").value("DUENO"))
                .andExpect(jsonPath("$.usuario.barberoId").value(nullValue()))
                .andExpect(jsonPath("$.usuario.barberoNombre").value(nullValue()))
                .andExpect(jsonPath("$.negocio.id").value(negocio.getId()))
                .andExpect(jsonPath("$.negocio.slug").value("brooklyn"));

        mockMvc.perform(get("/api/admin/negocio").session(sesion))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(negocio.getId()))
                .andExpect(jsonPath("$.slug").value("brooklyn"))
                .andExpect(jsonPath("$.nombre").value("Brooklyn Barbería 2.0"))
                .andExpect(jsonPath("$.direccion").value("Jr. Castilla 893, Magdalena del Mar, Lima"))
                .andExpect(jsonPath("$.telefono").value("+51912559429"))
                .andExpect(jsonPath("$.colorMarca").value("#C8FF3D"))
                .andExpect(jsonPath("$.zonaHoraria").value("America/Lima"))
                .andExpect(jsonPath("$.moneda").value("PEN"));
    }

    @Test
    void credencialesInvalidasDevuelven401GenericoSinRevelarSiElCorreoExiste() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocio);
        Negocio otro = guardarNegocio("otro", "Otro Negocio");
        guardarAdmin(otro, "inactivo@brooklyn.pe", "ClaveInactiva1!", "Usuario Inactivo", RolUsuario.DUENO, false);

        Cookie csrf = obtenerCsrf();

        // Contraseña incorrecta de un correo existente.
        MvcResult malaClave = login(CORREO, CLAVE_MALA, csrf, null);
        assertCredencialesInvalidas(malaClave);

        // Correo inexistente: misma respuesta que una contraseña incorrecta.
        MvcResult correoInexistente = login("nadie@brooklyn.pe", CLAVE, csrf, null);
        assertCredencialesInvalidas(correoInexistente);

        // Usuario inactivo con contraseña correcta: misma respuesta genérica.
        MvcResult inactivo = login("inactivo@brooklyn.pe", "ClaveInactiva1!", csrf, null);
        assertCredencialesInvalidas(inactivo);
    }

    @Test
    void cincoFallosBloqueanCon429HastaQueExpiraElBloqueo() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        Usuario admin = guardarAdminDemo(negocio);
        Cookie csrf = obtenerCsrf();
        String ip = "10.0.0.5";

        for (int intento = 1; intento <= 4; intento++) {
            MvcResult fallo = login(CORREO, CLAVE_MALA, csrf, ip);
            assertEquals(401, fallo.getResponse().getStatus(), "el fallo " + intento + " aún no bloquea");
            assertEquals(MENSAJE_CREDENCIALES, json(fallo, "$.mensaje"));
        }

        MvcResult quinto = login(CORREO, CLAVE_MALA, csrf, ip);
        assertEquals(429, quinto.getResponse().getStatus(), "el quinto fallo activa el bloqueo");
        assertEquals(MENSAJE_BLOQUEO, json(quinto, "$.mensaje"));
        assertEquals("900", quinto.getResponse().getHeader("Retry-After"));
        assertNull(quinto.getRequest().getSession(false));

        // Con credenciales correctas, mientras dure el bloqueo también responde 429 genérico.
        MvcResult correctoBloqueado = login(CORREO, CLAVE, csrf, ip);
        assertEquals(429, correctoBloqueado.getResponse().getStatus());
        assertEquals(MENSAJE_BLOQUEO, json(correctoBloqueado, "$.mensaje"));
        assertNull(correctoBloqueado.getRequest().getSession(false));
        assertNull(usuarioRepository.findById(admin.getId()).orElseThrow().getUltimoAccesoEn(),
                "un intento bloqueado no debe actualizar ultimo_acceso_en");

        // El bloqueo es por correo + IP: desde otra IP el mismo correo puede iniciar sesión.
        MvcResult otraIp = login(CORREO, CLAVE, csrf, "10.0.0.6");
        assertEquals(200, otraIp.getResponse().getStatus());

        // A los 14:59 el bloqueo sigue activo.
        reloj.avanzar(Duration.ofMinutes(14).plusSeconds(59));
        MvcResult casiExpirado = login(CORREO, CLAVE, csrf, ip);
        assertEquals(429, casiExpirado.getResponse().getStatus());

        // Al superar los 15 minutos el bloqueo expira y el login correcto funciona.
        reloj.avanzar(Duration.ofSeconds(2));
        MvcResult liberado = login(CORREO, CLAVE, csrf, ip);
        assertEquals(200, liberado.getResponse().getStatus());
        assertEquals(reloj.instant(), usuarioRepository.findById(admin.getId()).orElseThrow().getUltimoAccesoEn());
    }

    @Test
    void unExitoAntesDelUmbralReiniciaLosFallos() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocio);
        Cookie csrf = obtenerCsrf();

        for (int intento = 1; intento <= 4; intento++) {
            assertEquals(401, login(CORREO, CLAVE_MALA, csrf, null).getResponse().getStatus());
        }
        assertEquals(200, login(CORREO, CLAVE, csrf, null).getResponse().getStatus());

        // Si el éxito no hubiera reiniciado el contador, el primer fallo de esta tanda sería el quinto y daría 429.
        for (int intento = 1; intento <= 4; intento++) {
            assertEquals(401, login(CORREO, CLAVE_MALA, csrf, null).getResponse().getStatus());
        }
        assertEquals(200, login(CORREO, CLAVE, csrf, null).getResponse().getStatus());
    }

    @Test
    void correoDuplicadoEntreNegociosFallaCerrado() throws Exception {
        Negocio negocioA = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        Negocio negocioB = guardarNegocio("otra", "Otra Barbería");
        guardarAdmin(negocioA, CORREO, CLAVE, "Admin A", RolUsuario.DUENO, true);
        guardarAdmin(negocioB, CORREO, "OtraClave2026!", "Admin B", RolUsuario.DUENO, true);

        Cookie csrf = obtenerCsrf();
        MvcResult resultado = login(CORREO, CLAVE, csrf, null);

        assertCredencialesInvalidas(resultado);
    }

    @Test
    void validacionDevuelve400ConMensajeYErrores() throws Exception {
        Cookie csrf = obtenerCsrf();

        mockMvc.perform(postJson("/api/admin/auth/login", cuerpoLogin("no-es-correo", ""), csrf))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.mensaje").value("Datos inválidos"))
                .andExpect(jsonPath("$.errores.correo").exists())
                .andExpect(jsonPath("$.errores.contrasena").exists());

        mockMvc.perform(postJson("/api/admin/auth/login", "{esto no es json", csrf))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensaje").value("Solicitud inválida"));
    }

    // ------------------------------------------------------------ Sin sesión

    @Test
    void meYNegocioSinSesionDevuelven401Json() throws Exception {
        MvcResult me = mockMvc.perform(get("/api/admin/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.mensaje").value("No autenticado"))
                .andReturn();
        assertNull(me.getRequest().getSession(false), "una petición sin sesión no debe crear sesión");

        mockMvc.perform(get("/api/admin/negocio"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.mensaje").value("No autenticado"));

        mockMvc.perform(get("/api/admin/cualquier-cosa"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.mensaje").value("No autenticado"));
    }

    // ------------------------------------------------------------------ CSRF

    @Test
    void loginSinCsrfDevuelve403YConCsrfFunciona() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        Usuario admin = guardarAdminDemo(negocio);
        String cuerpo = cuerpoLogin(CORREO, CLAVE);

        MvcResult sinCsrf = mockMvc.perform(post("/api/admin/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cuerpo))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.mensaje").value("Token CSRF inválido o ausente"))
                .andReturn();
        assertNull(sinCsrf.getRequest().getSession(false));
        assertNull(usuarioRepository.findById(admin.getId()).orElseThrow().getUltimoAccesoEn());

        // Header CSRF que no coincide con la cookie XSRF-TOKEN enviada.
        MvcResult tokenInvalido = mockMvc.perform(post("/api/admin/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .cookie(new Cookie("XSRF-TOKEN", "token-de-la-cookie"))
                        .header("X-XSRF-TOKEN", "token-distinto-en-el-header")
                        .content(cuerpo))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.mensaje").value("Token CSRF inválido o ausente"))
                .andReturn();
        assertNull(tokenInvalido.getRequest().getSession(false));

        // Flujo real: GET /csrf entrega cookie + token y el POST los reenvía.
        Cookie csrf = obtenerCsrf();
        mockMvc.perform(postJson("/api/admin/auth/login", cuerpo, csrf))
                .andExpect(status().isOk());
    }

    @Test
    void logoutExigeCsrfEInvalidaLaSesion() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocio);
        Cookie csrf = obtenerCsrf();

        MvcResult login = mockMvc.perform(postJson("/api/admin/auth/login", cuerpoLogin(CORREO, CLAVE), csrf))
                .andExpect(status().isOk())
                .andReturn();
        MockHttpSession sesion = (MockHttpSession) login.getRequest().getSession(false);
        assertNotNull(sesion);

        // Logout sin CSRF: 403 y la sesión sigue viva.
        mockMvc.perform(post("/api/admin/auth/logout").session(sesion))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.mensaje").value("Token CSRF inválido o ausente"));
        assertFalse(sesion.isInvalid());
        mockMvc.perform(get("/api/admin/auth/me").session(sesion))
                .andExpect(status().isOk());

        // Logout con CSRF: 204 e invalida la sesión.
        mockMvc.perform(post("/api/admin/auth/logout")
                        .session(sesion)
                        .cookie(csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isNoContent());
        assertTrue(sesion.isInvalid(), "logout debe invalidar la sesión HTTP");

        mockMvc.perform(get("/api/admin/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.mensaje").value("No autenticado"));

        // Logout con CSRF pero sin sesión: 401 (exige autenticación).
        mockMvc.perform(post("/api/admin/auth/logout")
                        .cookie(csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.mensaje").value("No autenticado"));
    }

    // ---------------------------------------------------- Aislamiento por sesión

    @Test
    void elNegocioSaleDeLaSesionYNoSeCruzanEntreNegocios() throws Exception {
        Negocio negocioA = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        Negocio negocioB = guardarNegocio("otro", "Otra Barbería");
        guardarAdmin(negocioA, CORREO, CLAVE, "Admin A", RolUsuario.DUENO, true);
        guardarAdmin(negocioB, "admin@otro.pe", "OtraClave2026!", "Admin B", RolUsuario.DUENO, true);
        Cookie csrf = obtenerCsrf();

        MvcResult loginA = mockMvc.perform(postJson("/api/admin/auth/login", cuerpoLogin(CORREO, CLAVE), csrf))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.negocio.id").value(negocioA.getId()))
                .andReturn();
        MvcResult loginB = mockMvc.perform(postJson("/api/admin/auth/login",
                        cuerpoLogin("admin@otro.pe", "OtraClave2026!"), csrf))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.negocio.id").value(negocioB.getId()))
                .andReturn();

        MockHttpSession sesionA = (MockHttpSession) loginA.getRequest().getSession(false);
        MockHttpSession sesionB = (MockHttpSession) loginB.getRequest().getSession(false);
        assertNotNull(sesionA);
        assertNotNull(sesionB);
        assertNotEquals(sesionA.getId(), sesionB.getId());

        // A intenta forzar el negocio B por query param y header: se ignora y recibe su propio negocio.
        mockMvc.perform(get("/api/admin/negocio")
                        .session(sesionA)
                        .param("negocioId", String.valueOf(negocioB.getId()))
                        .param("id", String.valueOf(negocioB.getId()))
                        .header("X-Negocio-Id", String.valueOf(negocioB.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(negocioA.getId()))
                .andExpect(jsonPath("$.slug").value("brooklyn"))
                .andExpect(jsonPath("$.nombre").value("Brooklyn Barbería 2.0"));

        // B intenta forzar el negocio A: también recibe el suyo.
        mockMvc.perform(get("/api/admin/negocio")
                        .session(sesionB)
                        .param("negocioId", String.valueOf(negocioA.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(negocioB.getId()))
                .andExpect(jsonPath("$.slug").value("otro"))
                .andExpect(jsonPath("$.nombre").value("Otra Barbería"));

        mockMvc.perform(get("/api/admin/auth/me").session(sesionB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usuario.correo").value("admin@otro.pe"))
                .andExpect(jsonPath("$.negocio.id").value(negocioB.getId()));
    }

    @Test
    void usuarioDesactivadoPierdeElAccesoAunqueSuSesionSigaViva() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        Usuario admin = guardarAdminDemo(negocio);
        Cookie csrf = obtenerCsrf();

        MvcResult login = mockMvc.perform(postJson("/api/admin/auth/login", cuerpoLogin(CORREO, CLAVE), csrf))
                .andExpect(status().isOk())
                .andReturn();
        MockHttpSession sesion = (MockHttpSession) login.getRequest().getSession(false);
        assertNotNull(sesion);

        Usuario desactivado = usuarioRepository.findById(admin.getId()).orElseThrow();
        desactivado.setActivo(false);
        usuarioRepository.saveAndFlush(desactivado);

        mockMvc.perform(get("/api/admin/auth/me").session(sesion))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.mensaje").value("No autenticado"));
        mockMvc.perform(get("/api/admin/negocio").session(sesion))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.mensaje").value("No autenticado"));
    }

    @Test
    void elBarberoIniciaSesionVeSuPerfilPeroNoAccedeAlPanelDelDueno() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        Barbero leo = guardarBarbero(negocio, "Leo");
        guardarUsuarioBarbero(negocio, leo, "leo@brooklyn.pe", "ClaveBarbero1!", true);
        Cookie csrf = obtenerCsrf();

        MvcResult login = mockMvc.perform(postJson("/api/admin/auth/login",
                        cuerpoLogin("leo@brooklyn.pe", "ClaveBarbero1!"), csrf))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usuario.rol").value("BARBERO"))
                .andExpect(jsonPath("$.usuario.barberoId").value(leo.getId()))
                .andExpect(jsonPath("$.usuario.barberoNombre").value("Leo"))
                .andExpect(jsonPath("$.negocio.slug").value("brooklyn"))
                .andReturn();
        MockHttpSession sesion = (MockHttpSession) login.getRequest().getSession(false);
        assertNotNull(sesion);

        mockMvc.perform(get("/api/admin/auth/me").session(sesion))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usuario.rol").value("BARBERO"))
                .andExpect(jsonPath("$.usuario.barberoId").value(leo.getId()))
                .andExpect(jsonPath("$.usuario.barberoNombre").value("Leo"));

        // El rol BARBERO no puede usar endpoints del dueño.
        mockMvc.perform(get("/api/admin/negocio").session(sesion))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.mensaje").value("Acceso denegado"));
        mockMvc.perform(get("/api/admin/servicios").session(sesion))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.mensaje").value("Acceso denegado"));

        // Su propio perfil de barbero sí está disponible.
        mockMvc.perform(get("/api/barbero/perfil").session(sesion))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(leo.getId()))
                .andExpect(jsonPath("$.nombre").value("Leo"))
                .andExpect(jsonPath("$.negocio.slug").value("brooklyn"));
    }

    // ---------------------------------------------------------------- Helpers

    private Cookie obtenerCsrf() throws Exception {
        MvcResult resultado = mockMvc.perform(get("/api/admin/auth/csrf"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.headerName").value("X-XSRF-TOKEN"))
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andReturn();
        Cookie cookie = resultado.getResponse().getCookie("XSRF-TOKEN");
        assertNotNull(cookie, "GET /csrf debe emitir la cookie XSRF-TOKEN");
        assertFalse(cookie.isHttpOnly(), "XSRF-TOKEN no puede ser HttpOnly: Angular debe poder leerla");
        assertNotNull(cookie.getValue());
        assertFalse(cookie.getValue().isBlank());
        assertEquals(cookie.getValue(), json(resultado, "$.token"), "el token del cuerpo debe coincidir con la cookie");
        return cookie;
    }

    private MockHttpServletRequestBuilder postJson(String ruta, String cuerpo, Cookie csrf) {
        MockHttpServletRequestBuilder constructor = post(ruta)
                .contentType(MediaType.APPLICATION_JSON)
                .content(cuerpo);
        if (csrf != null) {
            constructor.cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue());
        }
        return constructor;
    }

    private String cuerpoLogin(String correo, String contrasena) {
        return "{\"correo\":\"" + correo + "\",\"contrasena\":\"" + contrasena + "\"}";
    }

    private MvcResult login(String correo, String contrasena, Cookie csrf, String ip) throws Exception {
        MockHttpServletRequestBuilder solicitud = postJson(
                "/api/admin/auth/login", cuerpoLogin(correo, contrasena), csrf);
        if (ip != null) {
            solicitud.with(peticion -> {
                peticion.setRemoteAddr(ip);
                return peticion;
            });
        }
        return mockMvc.perform(solicitud).andReturn();
    }

    private String json(MvcResult resultado, String rutaJson) throws Exception {
        return JsonPath.read(resultado.getResponse().getContentAsString(StandardCharsets.UTF_8), rutaJson);
    }

    private void assertCredencialesInvalidas(MvcResult resultado) throws Exception {
        assertEquals(401, resultado.getResponse().getStatus());
        assertTrue(resultado.getResponse().getContentType().startsWith(MediaType.APPLICATION_JSON_VALUE));
        assertEquals("{\"mensaje\":\"Credenciales inválidas\"}",
                resultado.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertNull(resultado.getRequest().getSession(false), "un login fallido no debe crear sesión");
        assertNull(resultado.getResponse().getCookie("JSESSIONID"), "un login fallido no debe emitir cookie de sesión");
    }
}
