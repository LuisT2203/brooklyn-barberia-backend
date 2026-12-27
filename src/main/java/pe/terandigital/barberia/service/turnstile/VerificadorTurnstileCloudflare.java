package pe.terandigital.barberia.service.turnstile;

import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import pe.terandigital.barberia.config.TurnstileProperties;

/**
 * Cliente HTTP del endpoint siteverify de Cloudflare Turnstile. Hace POST
 * {@code application/x-www-form-urlencoded} con {@code secret}, {@code response} y
 * {@code remoteip} (si hay IP), con timeouts de 5 s. Cualquier error de red, HTTP o JSON
 * devuelve {@code false} (fail-closed) y solo loguea un warning sin token ni secreto.
 */
@Component
@ConditionalOnProperty(
        prefix = "app.publico.turnstile",
        name = "verificador",
        havingValue = "real",
        matchIfMissing = true)
public class VerificadorTurnstileCloudflare implements VerificadorTurnstile {

    static final int MAX_TOKEN = 2048;
    private static final Logger log = LoggerFactory.getLogger(VerificadorTurnstileCloudflare.class);
    private static final JsonMapper JSON = new JsonMapper();

    private final TurnstileProperties propiedades;
    private final RestClient restClient;

    public VerificadorTurnstileCloudflare(TurnstileProperties propiedades) {
        this.propiedades = propiedades;
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory fabrica = new JdkClientHttpRequestFactory(httpClient);
        fabrica.setReadTimeout(Duration.ofSeconds(5));
        this.restClient = RestClient.builder().requestFactory(fabrica).build();
    }

    @Override
    public boolean verificar(String token, String ip) {
        if (!tokenValido(token)) {
            return false;
        }
        try {
            String respuesta = restClient.post()
                    .uri(propiedades.verifyUrl())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(construirFormulario(token, ip))
                    .retrieve()
                    .onStatus(estado -> estado.isError(), (solicitud, salida) -> {
                        throw new IllegalStateException("HTTP " + salida.getStatusCode().value());
                    })
                    .body(String.class);
            if (respuesta == null || respuesta.isBlank()) {
                return false;
            }
            JsonNode raiz = JSON.readTree(respuesta);
            JsonNode success = raiz == null ? null : raiz.get("success");
            return success != null && success.isBoolean() && success.booleanValue();
        } catch (RuntimeException ex) {
            log.warn("Verificación Turnstile fallida: {}", ex.getClass().getSimpleName());
            return false;
        }
    }

    static boolean tokenValido(String token) {
        return token != null
                && !token.isBlank()
                && token.length() <= MAX_TOKEN
                && token.matches("^[A-Za-z0-9._~+/=-]+$");
    }

    String construirFormulario(String token, String ip) {
        StringBuilder form = new StringBuilder("secret=")
                .append(URLEncoder.encode(propiedades.secretKey(), StandardCharsets.UTF_8))
                .append("&response=")
                .append(URLEncoder.encode(token, StandardCharsets.UTF_8));
        if (ip != null && !ip.isBlank()) {
            form.append("&remoteip=").append(URLEncoder.encode(ip, StandardCharsets.UTF_8));
        }
        return form.toString();
    }
}
