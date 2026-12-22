package pe.terandigital.barberia.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.soporte.BaseIntegracionTest;

/**
 * Flujo real de cookies contra Tomcat: jar de cookies, XSRF-TOKEN, JSESSIONID HttpOnly/SameSite=Lax,
 * /me, /negocio, logout y 401 posterior. Usa java.net.http.HttpClient con CookieManager.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SesionCookieRealTest extends BaseIntegracionTest {

    private static final String CORREO = "admin@brooklyn.pe";
    private static final String CLAVE = "Brooklyn2026!";

    @LocalServerPort
    private int puerto;

    @Test
    void flujoCompletoConCookiesReales() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocio);

        CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        HttpClient cliente = HttpClient.newBuilder()
                .cookieHandler(cookies)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();

        // 1. Sin sesión: /me y /negocio responden 401 JSON.
        HttpResponse<String> meSinSesion = cliente.send(get("/api/admin/auth/me"), bodyHandlerUtf8());
        assertEquals(401, meSinSesion.statusCode());
        assertJson(meSinSesion);
        assertEquals("No autenticado", JsonPath.read(meSinSesion.body(), "$.mensaje"));
        assertTrue(cabeceras(meSinSesion, "set-cookie").stream().noneMatch(c -> c.contains("JSESSIONID")));

        HttpResponse<String> negocioSinSesion = cliente.send(get("/api/admin/negocio"), bodyHandlerUtf8());
        assertEquals(401, negocioSinSesion.statusCode());
        assertJson(negocioSinSesion);

        // 2. Bootstrap CSRF: cookie XSRF-TOKEN legible por JS (sin HttpOnly) y token en el cuerpo.
        HttpResponse<String> csrf = cliente.send(get("/api/admin/auth/csrf"), bodyHandlerUtf8());
        assertEquals(200, csrf.statusCode());
        assertJson(csrf);
        String token = JsonPath.read(csrf.body(), "$.token");
        assertEquals("X-XSRF-TOKEN", JsonPath.read(csrf.body(), "$.headerName"));
        String setCookieCsrf = cabeceras(csrf, "set-cookie").stream()
                .filter(c -> c.startsWith("XSRF-TOKEN="))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Debe emitirse la cookie XSRF-TOKEN"));
        assertFalse(setCookieCsrf.toLowerCase().contains("httponly"));
        assertTrue(setCookieCsrf.contains("Path=/"));
        assertTrue(setCookieCsrf.toLowerCase().contains("samesite=lax"));
        assertTrue(setCookieCsrf.startsWith("XSRF-TOKEN=" + token + ";"));

        // 3. Login sin CSRF: 403 JSON y sin cookie de sesión.
        HttpResponse<String> loginSinCsrf = cliente.send(postJson("/api/admin/auth/login",
                cuerpoLogin(CORREO, CLAVE), null), bodyHandlerUtf8());
        assertEquals(403, loginSinCsrf.statusCode());
        assertJson(loginSinCsrf);
        assertTrue(cabeceras(loginSinCsrf, "set-cookie").stream().noneMatch(c -> c.contains("JSESSIONID")));

        // 4. Login con CSRF: 200, cookie JSESSIONID HttpOnly + SameSite=Lax (sin Secure en test/dev).
        HttpResponse<String> login = cliente.send(postJson("/api/admin/auth/login",
                cuerpoLogin(CORREO, CLAVE), token), bodyHandlerUtf8());
        assertEquals(200, login.statusCode());
        assertJson(login);
        assertEquals(CORREO, JsonPath.read(login.body(), "$.usuario.correo"));
        assertEquals("brooklyn", JsonPath.read(login.body(), "$.negocio.slug"));
        assertFalse(login.body().contains("contrasena"));
        assertFalse(login.body().contains("$2a$"));

        String setCookieSesion = cabeceras(login, "set-cookie").stream()
                .filter(c -> c.startsWith("JSESSIONID="))
                .findFirst()
                .orElseThrow(() -> new AssertionError("El login debe emitir la cookie JSESSIONID"));
        assertTrue(setCookieSesion.contains("HttpOnly"));
        assertTrue(setCookieSesion.toLowerCase().contains("samesite=lax"));
        assertFalse(setCookieSesion.toLowerCase().contains("secure"),
                "en dev/test la cookie de sesión no debe ser Secure (se sirve por http local)");

        // 5. El jar envía JSESSIONID automáticamente: /me y /negocio responden 200.
        HttpResponse<String> me = cliente.send(get("/api/admin/auth/me"), bodyHandlerUtf8());
        assertEquals(200, me.statusCode());
        assertEquals(CORREO, JsonPath.read(me.body(), "$.usuario.correo"));
        assertEquals("Administrador Brooklyn", JsonPath.read(me.body(), "$.usuario.nombre"));
        assertEquals("DUENO", JsonPath.read(me.body(), "$.usuario.rol"));

        HttpResponse<String> negocioResp = cliente.send(get("/api/admin/negocio"), bodyHandlerUtf8());
        assertEquals(200, negocioResp.statusCode());
        assertEquals("brooklyn", JsonPath.read(negocioResp.body(), "$.slug"));
        assertEquals("#C8FF3D", JsonPath.read(negocioResp.body(), "$.colorMarca"));

        // 6. Logout sin CSRF: 403 y la sesión sigue activa.
        HttpResponse<String> logoutSinCsrf = cliente.send(
                HttpRequest.newBuilder(uri("/api/admin/auth/logout"))
                        .POST(HttpRequest.BodyPublishers.noBody())
                        .build(),
                bodyHandlerUtf8());
        assertEquals(403, logoutSinCsrf.statusCode());
        assertJson(logoutSinCsrf);
        assertEquals(200, cliente.send(get("/api/admin/auth/me"), bodyHandlerUtf8()).statusCode());

        // 7. Logout con CSRF: 204 y /me vuelve a 401.
        HttpResponse<String> logout = cliente.send(postJson("/api/admin/auth/logout", null, token), bodyHandlerUtf8());
        assertEquals(204, logout.statusCode());

        HttpResponse<String> meTrasLogout = cliente.send(get("/api/admin/auth/me"), bodyHandlerUtf8());
        assertEquals(401, meTrasLogout.statusCode());
        assertJson(meTrasLogout);
        assertEquals("No autenticado", JsonPath.read(meTrasLogout.body(), "$.mensaje"));
    }

    // ---------------------------------------------------------------- Helpers

    private URI uri(String ruta) {
        return URI.create("http://127.0.0.1:" + puerto + ruta);
    }

    private HttpRequest get(String ruta) {
        return HttpRequest.newBuilder(uri(ruta)).GET().build();
    }

    private HttpRequest postJson(String ruta, String cuerpo, String csrf) {
        HttpRequest.Builder constructor = HttpRequest.newBuilder(uri(ruta))
                .header("Content-Type", "application/json");
        if (csrf != null) {
            constructor.header("X-XSRF-TOKEN", csrf);
        }
        if (cuerpo == null) {
            constructor.POST(HttpRequest.BodyPublishers.noBody());
        } else {
            constructor.POST(HttpRequest.BodyPublishers.ofString(cuerpo, StandardCharsets.UTF_8));
        }
        return constructor.build();
    }

    private String cuerpoLogin(String correo, String contrasena) {
        return "{\"correo\":\"" + correo + "\",\"contrasena\":\"" + contrasena + "\"}";
    }

    private HttpResponse.BodyHandler<String> bodyHandlerUtf8() {
        return HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8);
    }

    private List<String> cabeceras(HttpResponse<?> respuesta, String nombre) {
        return respuesta.headers().allValues(nombre);
    }

    private void assertJson(HttpResponse<?> respuesta) {
        Optional<String> contentType = respuesta.headers().firstValue("content-type");
        assertNotNull(contentType.orElse(null));
        assertTrue(contentType.get().toLowerCase().startsWith("application/json"),
                "Se esperaba content-type JSON y fue: " + contentType.get());
    }
}
