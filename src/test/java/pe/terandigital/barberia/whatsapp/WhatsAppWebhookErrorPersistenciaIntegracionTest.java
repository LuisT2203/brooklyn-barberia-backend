package pe.terandigital.barberia.whatsapp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.config.WhatsAppProperties;
import pe.terandigital.barberia.publico.PublicoBaseIntegracionTest;
import pe.terandigital.barberia.repository.EventoWhatsAppRepository;
import pe.terandigital.barberia.service.whatsapp.FirmaWebhookYCloud;
import pe.terandigital.barberia.soporte.RelojMutableConfig;

/** Error de persistencia al procesar el webhook: 503 para que YCloud reintente. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(RelojMutableConfig.class)
class WhatsAppWebhookErrorPersistenciaIntegracionTest extends PublicoBaseIntegracionTest {

    @Autowired
    private WhatsAppProperties whatsappProperties;

    @MockitoBean
    private EventoWhatsAppRepository eventoWhatsAppRepository;

    @Test
    void errorDeBaseDeDatosEnWebhookDevuelve503() throws Exception {
        when(eventoWhatsAppRepository.existsByEventoId(anyString()))
                .thenThrow(new DataAccessResourceFailureException("base de datos no disponible"));
        byte[] cuerpo = ("{\"id\":\"evt-db-error\",\"type\":\"whatsapp.message.updated\","
                + "\"whatsappMessage\":{\"id\":\"m1\",\"status\":\"delivered\"}}")
                .getBytes(StandardCharsets.UTF_8);
        String firma = FirmaWebhookYCloud.firmar(
                reloj.instant().getEpochSecond(), cuerpo, whatsappProperties.webhookSecret());
        MvcResult resultado = mockMvc.perform(post("/api/publico/whatsapp/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cuerpo)
                        .header("YCloud-Signature", firma))
                .andReturn();
        assertEquals(503, resultado.getResponse().getStatus());
    }
}
