package pe.terandigital.barberia.soporte;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Utilidades compartidas por las pruebas de API con MockMvc: bootstrap de CSRF, login y
 * peticiones autenticadas con cookie + header X-XSRF-TOKEN.
 */
public final class ApiPruebaSoporte {

    private ApiPruebaSoporte() {
    }

    public record SesionPrueba(MockHttpSession sesion, Cookie csrf) {
    }

    public static Cookie obtenerCsrf(MockMvc mockMvc) throws Exception {
        MvcResult resultado = mockMvc.perform(get("/api/admin/auth/csrf"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.headerName").value("X-XSRF-TOKEN"))
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andReturn();
        Cookie cookie = resultado.getResponse().getCookie("XSRF-TOKEN");
        assertNotNull(cookie, "GET /csrf debe emitir la cookie XSRF-TOKEN");
        assertFalse(cookie.isHttpOnly(), "XSRF-TOKEN no puede ser HttpOnly: Angular debe poder leerla");
        assertEquals(cookie.getValue(), json(resultado, "$.token"));
        return cookie;
    }

    public static String cuerpoLogin(String correo, String contrasena) {
        return "{\"correo\":\"" + correo + "\",\"contrasena\":\"" + contrasena + "\"}";
    }

    public static MockHttpServletRequestBuilder postJson(String ruta, String cuerpo, Cookie csrf) {
        MockHttpServletRequestBuilder builder = post(ruta)
                .contentType(MediaType.APPLICATION_JSON)
                .content(cuerpo);
        return conCsrf(builder, csrf);
    }

    public static MockHttpServletRequestBuilder putJson(String ruta, String cuerpo, Cookie csrf) {
        MockHttpServletRequestBuilder builder = put(ruta)
                .contentType(MediaType.APPLICATION_JSON)
                .content(cuerpo);
        return conCsrf(builder, csrf);
    }

    public static MockHttpServletRequestBuilder conCsrf(MockHttpServletRequestBuilder builder, Cookie csrf) {
        if (csrf != null) {
            builder.cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue());
        }
        return builder;
    }

    public static MvcResult login(MockMvc mockMvc, String correo, String contrasena, Cookie csrf) throws Exception {
        return mockMvc.perform(postJson("/api/admin/auth/login", cuerpoLogin(correo, contrasena), csrf))
                .andReturn();
    }

    /** Obtiene CSRF e inicia sesión esperando 200; devuelve la sesión y la cookie CSRF. */
    public static SesionPrueba iniciarSesion(MockMvc mockMvc, String correo, String contrasena) throws Exception {
        Cookie csrf = obtenerCsrf(mockMvc);
        MvcResult resultado = mockMvc.perform(postJson(
                        "/api/admin/auth/login", cuerpoLogin(correo, contrasena), csrf))
                .andExpect(status().isOk())
                .andReturn();
        MockHttpSession sesion = (MockHttpSession) resultado.getRequest().getSession(false);
        assertNotNull(sesion, "el login debe crear la sesión HTTP");
        return new SesionPrueba(sesion, csrf);
    }

    public static MvcResult getConSesion(MockMvc mockMvc, String ruta, SesionPrueba sesion) throws Exception {
        return mockMvc.perform(get(ruta).session(sesion.sesion())).andReturn();
    }

    public static MvcResult postConSesion(
            MockMvc mockMvc, String ruta, String cuerpo, SesionPrueba sesion) throws Exception {
        MockHttpServletRequestBuilder builder = post(ruta)
                .contentType(MediaType.APPLICATION_JSON)
                .content(cuerpo == null ? "" : cuerpo)
                .session(sesion.sesion());
        return mockMvc.perform(conCsrf(builder, sesion.csrf())).andReturn();
    }

    public static MvcResult putConSesion(
            MockMvc mockMvc, String ruta, String cuerpo, SesionPrueba sesion) throws Exception {
        MockHttpServletRequestBuilder builder = put(ruta)
                .contentType(MediaType.APPLICATION_JSON)
                .content(cuerpo)
                .session(sesion.sesion());
        return mockMvc.perform(conCsrf(builder, sesion.csrf())).andReturn();
    }

    public static MvcResult deleteConSesion(MockMvc mockMvc, String ruta, SesionPrueba sesion) throws Exception {
        MockHttpServletRequestBuilder builder = delete(ruta).session(sesion.sesion());
        return mockMvc.perform(conCsrf(builder, sesion.csrf())).andReturn();
    }

    public static String json(MvcResult resultado, String rutaJson) throws Exception {
        return JsonPath.read(resultado.getResponse().getContentAsString(StandardCharsets.UTF_8), rutaJson);
    }

    @SuppressWarnings("unchecked")
    public static <T> T jsonCrudo(MvcResult resultado, String rutaJson) throws Exception {
        return (T) JsonPath.read(resultado.getResponse().getContentAsString(StandardCharsets.UTF_8), rutaJson);
    }

    public static String cuerpo(MvcResult resultado) throws Exception {
        return resultado.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    public static int estado(MvcResult resultado) {
        return resultado.getResponse().getStatus();
    }
}
