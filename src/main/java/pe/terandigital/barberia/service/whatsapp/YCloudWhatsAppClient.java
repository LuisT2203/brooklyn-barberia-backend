package pe.terandigital.barberia.service.whatsapp;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import pe.terandigital.barberia.config.WhatsAppProperties;

/**
 * Cliente HTTP de YCloud para enviar plantillas de WhatsApp.
 *
 * <p>Usa {@code POST {base}/whatsapp/messages/sendDirectly} para envíos síncronos (OTP) y
 * {@code POST {base}/whatsapp/messages} para la cola (confirmaciones y recordatorios). La API
 * key viaja solo en el header {@code X-API-Key}. {@code from} es el número emisor E.164 del
 * negocio. Si {@code app.whatsapp.boton-url-habilitado=true} y la plantilla recibe un sufijo de
 * botón, se agrega el componente {@code button} con {@code sub_type=url} e {@code index=0}.
 *
 * <p>Los errores se traducen a {@link ErrorEnvioWhatsAppException} con un motivo corto y sin
 * cuerpo de respuesta ni datos del mensaje, para no filtrar códigos OTP en logs/auditoría.
 */
@Component
@ConditionalOnProperty(prefix = "app.whatsapp", name = "proveedor", havingValue = "ycloud", matchIfMissing = true)
public class YCloudWhatsAppClient implements ProveedorWhatsApp {

    private final WhatsAppProperties propiedades;
    private final RestClient restClient;

    @Autowired
    public YCloudWhatsAppClient(WhatsAppProperties propiedades) {
        this(propiedades, crearRestClient());
    }

    YCloudWhatsAppClient(WhatsAppProperties propiedades, RestClient restClient) {
        this.propiedades = propiedades;
        this.restClient = restClient;
    }

    @Override
    public ResultadoEnvioWhatsApp enviarPlantilla(EnvioPlantillaWhatsApp envio) {
        Map<String, Object> payload = construirPayload(envio);
        String url = construirUrl(envio.directo());
        Map<String, Object> respuesta;
        try {
            respuesta = restClient.post()
                    .uri(url)
                    .header("X-API-Key", propiedades.apiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .onStatus(estado -> estado.isError(), (solicitud, salida) -> {
                        throw new ErrorEnvioWhatsAppException(
                                "HTTP_" + salida.getStatusCode().value(),
                                "YCloud respondió con error HTTP " + salida.getStatusCode().value());
                    })
                    .body(new ParameterizedTypeReference<Map<String, Object>>() {
                    });
        } catch (ErrorEnvioWhatsAppException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw new ErrorEnvioWhatsAppException("RED", "No se pudo conectar con YCloud");
        }
        if (respuesta == null) {
            throw new ErrorEnvioWhatsAppException("RESPUESTA_INVALIDA", "YCloud devolvió una respuesta vacía");
        }
        return new ResultadoEnvioWhatsApp(texto(respuesta.get("id")), texto(respuesta.get("wamid")));
    }

    /** Arma el JSON de la plantilla según el formato de YCloud (testeable sin red). */
    public Map<String, Object> construirPayload(EnvioPlantillaWhatsApp envio) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("from", propiedades.fromPhone());
        payload.put("to", envio.telefonoE164());
        payload.put("type", "template");
        if (envio.externalId() != null && !envio.externalId().isBlank()) {
            payload.put("externalId", envio.externalId());
        }

        Map<String, Object> plantilla = new LinkedHashMap<>();
        plantilla.put("name", envio.plantilla());
        Map<String, Object> idioma = new LinkedHashMap<>();
        idioma.put("code", propiedades.idioma());
        plantilla.put("language", idioma);

        List<Map<String, Object>> componentes = new ArrayList<>();
        if (!envio.parametrosCuerpo().isEmpty()) {
            Map<String, Object> cuerpo = new LinkedHashMap<>();
            cuerpo.put("type", "body");
            List<Map<String, Object>> parametros = new ArrayList<>();
            for (String valor : envio.parametrosCuerpo()) {
                parametros.add(componenteTexto(valor));
            }
            cuerpo.put("parameters", parametros);
            componentes.add(cuerpo);
        }
        boolean hayParametroBoton = envio.parametroBotonUrl() != null
                && !envio.parametroBotonUrl().isBlank();
        // En envíos directos (plantilla Authentication con botón Copy code) el botón es parte
        // del contrato de la plantilla y se envía siempre con el código; el flag
        // boton-url-habilitado solo controla el botón URL de las plantillas Utility.
        boolean incluirBoton = hayParametroBoton
                && (envio.directo() || propiedades.botonUrlActivo());
        if (incluirBoton) {
            Map<String, Object> boton = new LinkedHashMap<>();
            boton.put("type", "button");
            boton.put("sub_type", "url");
            boton.put("index", 0);
            List<Map<String, Object>> parametros = new ArrayList<>();
            parametros.add(componenteTexto(envio.parametroBotonUrl()));
            boton.put("parameters", parametros);
            componentes.add(boton);
        }
        plantilla.put("components", componentes);
        payload.put("template", plantilla);
        return payload;
    }

    /** Selecciona el endpoint síncrono (OTP) o la cola normal según {@code directo}. */
    public String construirUrl(boolean directo) {
        return propiedades.baseUrl()
                + (directo ? "/whatsapp/messages/sendDirectly" : "/whatsapp/messages");
    }

    private static Map<String, Object> componenteTexto(String valor) {
        Map<String, Object> parametro = new LinkedHashMap<>();
        parametro.put("type", "text");
        parametro.put("text", valor);
        return parametro;
    }

    private static String texto(Object valor) {
        return valor == null ? null : String.valueOf(valor);
    }

    private static RestClient crearRestClient() {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory fabrica = new JdkClientHttpRequestFactory(httpClient);
        fabrica.setReadTimeout(Duration.ofSeconds(10));
        return RestClient.builder().requestFactory(fabrica).build();
    }
}
