package pe.terandigital.barberia.whatsapp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.soporte.RelojMutableConfig;

/** Webhook con el interruptor maestro apagado: responde 404 sin validar firma ni persistir. */
@SpringBootTest(properties = {
        "app.whatsapp.habilitado=false",
        "app.whatsapp.api-key=",
        "app.whatsapp.from-phone=",
        "app.whatsapp.otp-pepper="
})
@AutoConfigureMockMvc
@Import(RelojMutableConfig.class)
class WhatsAppWebhookDeshabilitadoIntegracionTest extends NotificacionBaseIntegracionTest {

    private MvcResult postRaw(byte[] cuerpo, String firma) throws Exception {
        var req = post("/api/publico/whatsapp/webhook")
                .contentType(MediaType.APPLICATION_JSON)
                .content(cuerpo);
        if (firma != null) {
            req.header("YCloud-Signature", firma);
        }
        return mockMvc.perform(req).andReturn();
    }

    @Test
    void webhookDeshabilitadoDevuelve404SinPersistirNiValidarFirma() throws Exception {
        assertFalse(whatsappProperties.activo());
        byte[] cuerpo = ("{\"id\":\"evt-disabled\",\"type\":\"whatsapp.message.updated\","
                + "\"whatsappMessage\":{\"id\":\"m1\",\"status\":\"delivered\"}}")
                .getBytes(StandardCharsets.UTF_8);
        assertEquals(404, postRaw(cuerpo, null).getResponse().getStatus());
        String firma = pe.terandigital.barberia.service.whatsapp.FirmaWebhookYCloud.firmar(
                reloj.instant().getEpochSecond(), cuerpo, whatsappProperties.webhookSecret());
        assertEquals(404, postRaw(cuerpo, firma).getResponse().getStatus());
        assertEquals(0, eventoWhatsAppRepository.count());
        assertEquals(0, contarAuditoria("whatsapp.estado"));
        assertEquals(0, contarAuditoria("whatsapp.opt_out"));
    }
}
