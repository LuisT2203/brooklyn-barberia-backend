package pe.terandigital.barberia.service.whatsapp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import pe.terandigital.barberia.config.WhatsAppProperties;

/**
 * Pruebas unitarias del payload y la selección de endpoint de YCloud, sin red. Verifica la
 * plantilla Authentication síncrona y una plantilla Utility con varios parámetros + botón URL.
 */
class YCloudWhatsAppClientTest {

    private static WhatsAppProperties propiedades(boolean botonUrlHabilitado) {
        return new WhatsAppProperties(
                true,
                true,
                "ycloud",
                "api-key-ficticia",
                "+51912559429",
                "https://api.ycloud.test/v2/",
                "webhook-ficticio",
                "pepper-ficticio",
                "es_PE",
                "verificacion_telefono",
                "confirmacion_cita",
                "recordatorio_cita_24h",
                "recordatorio_cita_2h",
                botonUrlHabilitado);
    }

    @SuppressWarnings("unchecked")
    @Test
    void construyePayloadDeVerificacionSincronaConBodyYBotonCopiaCodigo() {
        YCloudWhatsAppClient cliente = new YCloudWhatsAppClient(propiedades(true));
        EnvioPlantillaWhatsApp envio = new EnvioPlantillaWhatsApp(
                "+51987654321",
                "verificacion_telefono",
                List.of("482913"),
                "482913",
                "otp-15",
                true);

        Map<String, Object> payload = cliente.construirPayload(envio);
        assertEquals("+51912559429", payload.get("from"));
        assertEquals("+51987654321", payload.get("to"));
        assertEquals("template", payload.get("type"));
        assertEquals("otp-15", payload.get("externalId"));

        Map<String, Object> template = (Map<String, Object>) payload.get("template");
        assertEquals("verificacion_telefono", template.get("name"));
        assertEquals("es_PE", ((Map<String, Object>) template.get("language")).get("code"));

        List<Map<String, Object>> componentes = (List<Map<String, Object>>) template.get("components");
        assertEquals(2, componentes.size());

        Map<String, Object> cuerpo = componentes.get(0);
        assertEquals("body", cuerpo.get("type"));
        List<Map<String, Object>> parametrosCuerpo =
                (List<Map<String, Object>>) cuerpo.get("parameters");
        assertEquals(1, parametrosCuerpo.size());
        assertEquals("text", parametrosCuerpo.get(0).get("type"));
        assertEquals("482913", parametrosCuerpo.get(0).get("text"));

        // Copy code: mismo código en body y en el componente button (sub_type=url, index=0).
        Map<String, Object> boton = componentes.get(1);
        assertEquals("button", boton.get("type"));
        assertEquals("url", boton.get("sub_type"));
        assertEquals(0, boton.get("index"));
        List<Map<String, Object>> parametrosBoton =
                (List<Map<String, Object>>) boton.get("parameters");
        assertEquals(1, parametrosBoton.size());
        assertEquals("text", parametrosBoton.get(0).get("type"));
        assertEquals("482913", parametrosBoton.get(0).get("text"));
        assertEquals(parametrosCuerpo.get(0).get("text"), parametrosBoton.get(0).get("text"));
    }

    @SuppressWarnings("unchecked")
    @Test
    void envioDirectoOtpSiempreIncluyeBotonAunqueBotonUrlDeUtilityEsteApagado() {
        YCloudWhatsAppClient cliente = new YCloudWhatsAppClient(propiedades(false));
        EnvioPlantillaWhatsApp envio = new EnvioPlantillaWhatsApp(
                "+51987654321",
                "verificacion_telefono",
                List.of("731204"),
                "731204",
                "otp-16",
                true);

        Map<String, Object> template = (Map<String, Object>) cliente.construirPayload(envio).get("template");
        List<Map<String, Object>> componentes = (List<Map<String, Object>>) template.get("components");
        assertEquals(2, componentes.size());
        assertEquals("body", componentes.get(0).get("type"));
        Map<String, Object> boton = componentes.get(1);
        assertEquals("button", boton.get("type"));
        assertEquals("url", boton.get("sub_type"));
        assertEquals(0, boton.get("index"));
        List<Map<String, Object>> parametrosBoton =
                (List<Map<String, Object>>) boton.get("parameters");
        assertEquals("731204", parametrosBoton.get(0).get("text"));
    }

    @SuppressWarnings("unchecked")
    @Test
    void construyePayloadUtilityConVariosParametrosYBotonUrl() {
        YCloudWhatsAppClient cliente = new YCloudWhatsAppClient(propiedades(true));
        EnvioPlantillaWhatsApp envio = new EnvioPlantillaWhatsApp(
                "+51987654321",
                "confirmacion_cita",
                List.of("Ana Pérez", "Brooklyn Barbería 2.0", "Corte clásico", "21/12/2026 16:00", "Leo"),
                "gestionTokenDePrueba123",
                null,
                false);

        Map<String, Object> payload = cliente.construirPayload(envio);
        assertFalse(payload.containsKey("externalId"));
        Map<String, Object> template = (Map<String, Object>) payload.get("template");
        assertEquals("confirmacion_cita", template.get("name"));
        List<Map<String, Object>> componentes = (List<Map<String, Object>>) template.get("components");
        assertEquals(2, componentes.size());

        Map<String, Object> cuerpo = componentes.get(0);
        assertEquals("body", cuerpo.get("type"));
        List<Map<String, Object>> parametrosCuerpo = (List<Map<String, Object>>) cuerpo.get("parameters");
        assertEquals(5, parametrosCuerpo.size());
        assertEquals("Ana Pérez", parametrosCuerpo.get(0).get("text"));
        assertEquals("Leo", parametrosCuerpo.get(4).get("text"));

        Map<String, Object> boton = componentes.get(1);
        assertEquals("button", boton.get("type"));
        assertEquals("url", boton.get("sub_type"));
        assertEquals(0, boton.get("index"));
        List<Map<String, Object>> parametrosBoton = (List<Map<String, Object>>) boton.get("parameters");
        assertEquals(1, parametrosBoton.size());
        assertEquals("text", parametrosBoton.get(0).get("type"));
        assertEquals("gestionTokenDePrueba123", parametrosBoton.get(0).get("text"));
    }

    @SuppressWarnings("unchecked")
    @Test
    void omiteElBotonCuandoLaPropiedadEstaApagada() {
        YCloudWhatsAppClient cliente = new YCloudWhatsAppClient(propiedades(false));
        EnvioPlantillaWhatsApp envio = new EnvioPlantillaWhatsApp(
                "+51987654321",
                "confirmacion_cita",
                List.of("Ana", "Brooklyn", "Corte", "21/12/2026 16:00", "Leo"),
                "tokenGestion",
                null,
                false);
        Map<String, Object> template = (Map<String, Object>) cliente.construirPayload(envio).get("template");
        List<Map<String, Object>> componentes = (List<Map<String, Object>>) template.get("components");
        assertEquals(1, componentes.size());
        assertEquals("body", componentes.get(0).get("type"));
    }

    @Test
    void seleccionaEndpointSincronoParaOtpYColaParaElResto() {
        YCloudWhatsAppClient cliente = new YCloudWhatsAppClient(propiedades(true));
        assertEquals("https://api.ycloud.test/v2/whatsapp/messages/sendDirectly",
                cliente.construirUrl(true));
        assertEquals("https://api.ycloud.test/v2/whatsapp/messages", cliente.construirUrl(false));
        assertTrue(cliente.construirUrl(false).endsWith("/whatsapp/messages"));
        assertNull(new EnvioPlantillaWhatsApp("+51987654321", "t", null, null, null, false)
                .parametroBotonUrl());
    }
}
