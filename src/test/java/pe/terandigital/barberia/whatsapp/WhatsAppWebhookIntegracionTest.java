package pe.terandigital.barberia.whatsapp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import pe.terandigital.barberia.service.NotificacionService;
import pe.terandigital.barberia.service.whatsapp.FirmaWebhookYCloud;
import pe.terandigital.barberia.service.whatsapp.WhatsAppWebhookService;
import pe.terandigital.barberia.soporte.RelojMutableConfig;

/**
 * Webhook YCloud de punta a punta con proveedor falso: firma, respuestas 404/401/400/413/204,
 * idempotencia, estados de entrega con protección contra desorden, opt-out entrante y
 * exclusión de los límites de uso públicos.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(RelojMutableConfig.class)
class WhatsAppWebhookIntegracionTest extends NotificacionBaseIntegracionTest {

    private static final String RUTA_WEBHOOK = "/api/publico/whatsapp/webhook";

    private record EnvioBd(long citaId, String clave, String messageId, String wamid) {
    }

    private byte[] bytes(String texto) {
        return texto.getBytes(StandardCharsets.UTF_8);
    }

    private MvcResult postRaw(byte[] cuerpo, String firma) throws Exception {
        MockHttpServletRequestBuilder req = post(RUTA_WEBHOOK)
                .contentType(MediaType.APPLICATION_JSON)
                .content(cuerpo);
        if (firma != null) {
            req.header("YCloud-Signature", firma);
        }
        return mockMvc.perform(req).andReturn();
    }

    private MvcResult postFirmado(String json) throws Exception {
        byte[] cuerpo = bytes(json);
        return postRaw(cuerpo, firmar(cuerpo, reloj.instant().getEpochSecond()));
    }

    private String firmar(byte[] cuerpo, long timestamp) {
        return FirmaWebhookYCloud.firmar(timestamp, cuerpo, whatsappProperties.webhookSecret());
    }

    private String envelope(String id, String type, Map<String, Object> extra) {
        Map<String, Object> raiz = new LinkedHashMap<>();
        raiz.put("id", id);
        raiz.put("type", type);
        raiz.put("apiVersion", "v2");
        raiz.put("createTime", "2026-12-21T15:10:00Z");
        if (extra != null) {
            raiz.putAll(extra);
        }
        return JSON.writeValueAsString(raiz);
    }

    private String mensajeActualizado(
            String eventId,
            String messageId,
            String wamid,
            String status,
            String errorCode,
            String errorMessage) {
        Map<String, Object> mensaje = new LinkedHashMap<>();
        if (messageId != null) {
            mensaje.put("id", messageId);
        }
        if (wamid != null) {
            mensaje.put("wamid", wamid);
        }
        if (status != null) {
            mensaje.put("status", status);
        }
        if (errorCode != null) {
            mensaje.put("errorCode", errorCode);
        }
        if (errorMessage != null) {
            mensaje.put("errorMessage", errorMessage);
        }
        return envelope(eventId, WhatsAppWebhookService.EVENTO_MENSAJE_ACTUALIZADO,
                Map.of("whatsappMessage", mensaje));
    }

    private String mensajeEntrante(String eventId, String from, String tipo, String texto) {
        Map<String, Object> entrante = new LinkedHashMap<>();
        if (from != null) {
            entrante.put("from", from);
        }
        if (tipo != null) {
            entrante.put("type", tipo);
        }
        if (texto != null) {
            entrante.put("text", Map.of("body", texto));
        }
        return envelope(eventId, WhatsAppWebhookService.EVENTO_MENSAJE_ENTRANTE,
                Map.of("whatsappInboundMessage", entrante));
    }

    private EnvioBd prepararNotificacionEnviada(String telefono, String inicio) throws Exception {
        long citaId = reservarYConfirmarComoDueno("Ana Pérez", telefono, inicio);
        assertEquals(1, notificacionService.despacharPendientes());
        String clave = "CONFIRMACION:" + citaId;
        assertEquals("ENVIADA", estadoPorClave(clave));
        return new EnvioBd(citaId, clave, proveedorMessageIdPorClave(clave), wamidPorClave(clave));
    }

    @Test
    void deliveredYReadActualizanEstadoGuardanWamidYNoDegradanPorDesorden() throws Exception {
        EnvioBd envio = prepararNotificacionEnviada("987654321", "2026-12-21T11:30");
        jdbcTemplate.update("UPDATE notificacion SET wamid = NULL WHERE idempotency_key = ?", envio.clave());
        assertEquals(1, fake.totalEnvios());

        // accepted con wamid: guarda wamid sin cambiar estado ni auditar estado.
        MvcResult aceptado = postFirmado(mensajeActualizado(
                "evt-accepted", envio.messageId(), "wamid-acc", "accepted", null, null));
        assertEquals(204, aceptado.getResponse().getStatus());
        assertEquals("ENVIADA", estadoPorClave(envio.clave()));
        assertEquals("wamid-acc", wamidPorClave(envio.clave()));
        assertEquals(0, contarAuditoria(NotificacionService.ACCION_ESTADO));

        // delivered -> ENTREGADA, guarda wamid y audita estado.
        MvcResult entregado = postFirmado(mensajeActualizado(
                "evt-delivered-1", envio.messageId(), "wamid-webhook-1", "delivered", null, null));
        assertEquals(204, entregado.getResponse().getStatus());
        assertEquals("ENTREGADA", estadoPorClave(envio.clave()));
        assertEquals("wamid-webhook-1", wamidPorClave(envio.clave()));
        assertEquals(1, contarAuditoria(NotificacionService.ACCION_ESTADO));
        String datos = datosAuditoria(NotificacionService.ACCION_ESTADO).replaceAll("\\s+", "");
        assertTrue(datos.contains("\"estadoAnterior\":\"ENVIADA\""), "datos: " + datos);
        assertTrue(datos.contains("\"estado\":\"ENTREGADA\""), "datos: " + datos);
        assertFalse(datos.contains("987654321"));
        assertFalse(datos.contains("+51987654321"));

        // read -> LEIDA.
        assertEquals(204, postFirmado(mensajeActualizado(
                "evt-read-1", envio.messageId(), "wamid-webhook-1", "read", null, null))
                .getResponse().getStatus());
        assertEquals("LEIDA", estadoPorClave(envio.clave()));
        assertEquals(2, contarAuditoria(NotificacionService.ACCION_ESTADO));

        // Desorden: delivered/sent posteriores a LEIDA no bajan el estado ni auditan.
        assertEquals(204, postFirmado(mensajeActualizado(
                "evt-old-delivered", envio.messageId(), "wamid-webhook-1", "delivered", null, null))
                .getResponse().getStatus());
        assertEquals(204, postFirmado(mensajeActualizado(
                "evt-old-sent", envio.messageId(), "wamid-webhook-1", "sent", null, null))
                .getResponse().getStatus());
        assertEquals("LEIDA", estadoPorClave(envio.clave()));
        assertEquals(2, contarAuditoria(NotificacionService.ACCION_ESTADO));
        assertEquals(1, fake.totalEnvios(), "el webhook nunca reenvía mensajes");
    }

    @Test
    void failedGuardaErrorTruncadoYPuedePasarADeliveredPorWebhookPosterior() throws Exception {
        EnvioBd envio = prepararNotificacionEnviada("987654322", "2026-12-21T11:30");
        String errorLargo = "Mensaje rechazado " + "X".repeat(700);

        MvcResult fallido = postFirmado(mensajeActualizado(
                "evt-failed-1", envio.messageId(), "wamid-webhook-2", "failed", "131047", errorLargo));
        assertEquals(204, fallido.getResponse().getStatus());
        assertEquals("FALLIDA", estadoPorClave(envio.clave()));
        String error = errorPorClave(envio.clave());
        assertEquals(500, error.length(), "error del webhook truncado a 500");
        assertTrue(error.startsWith("131047: Mensaje rechazado"));
        assertEquals(1, contarAuditoria(NotificacionService.ACCION_ESTADO));
        assertTrue(datosAuditoria(NotificacionService.ACCION_ESTADO).replaceAll("\\s+", "")
                .contains("\"estado\":\"FALLIDA\""));

        // sent no revive una FALLIDA.
        assertEquals(204, postFirmado(mensajeActualizado(
                "evt-sent-after-failed", envio.messageId(), "wamid-webhook-2", "sent", null, null))
                .getResponse().getStatus());
        assertEquals("FALLIDA", estadoPorClave(envio.clave()));
        assertEquals(1, contarAuditoria(NotificacionService.ACCION_ESTADO));

        // delivered posterior sí corrige FALLIDA -> ENTREGADA y limpia el error.
        assertEquals(204, postFirmado(mensajeActualizado(
                "evt-delivered-after-failed", envio.messageId(), "wamid-webhook-2", "delivered", null, null))
                .getResponse().getStatus());
        assertEquals("ENTREGADA", estadoPorClave(envio.clave()));
        assertNull(errorPorClave(envio.clave()));
        assertEquals(2, contarAuditoria(NotificacionService.ACCION_ESTADO));

        // failed posterior a ENTREGADA no degrada.
        assertEquals(204, postFirmado(mensajeActualizado(
                "evt-failed-after-delivered", envio.messageId(), "wamid-webhook-2", "failed", "500", "tarde"))
                .getResponse().getStatus());
        assertEquals("ENTREGADA", estadoPorClave(envio.clave()));
        assertEquals(2, contarAuditoria(NotificacionService.ACCION_ESTADO));

        // delivered -> read actualiza a LEIDA una última vez.
        assertEquals(204, postFirmado(mensajeActualizado(
                "evt-read-after-delivered", envio.messageId(), "wamid-webhook-2", "read", null, null))
                .getResponse().getStatus());
        assertEquals("LEIDA", estadoPorClave(envio.clave()));
        assertEquals(3, contarAuditoria(NotificacionService.ACCION_ESTADO));
    }

    @Test
    void mensajeActualizadoBuscaTambienPorWamidSiElIdNoCoincide() throws Exception {
        EnvioBd envio = prepararNotificacionEnviada("987654325", "2026-12-21T11:30");
        assertEquals("wamid-fake-1", envio.wamid());
        assertEquals(204, postFirmado(mensajeActualizado(
                "evt-wamid-fallback", "id-ycloud-distinto", envio.wamid(), "delivered", null, null))
                .getResponse().getStatus());
        assertEquals("ENTREGADA", estadoPorClave(envio.clave()));
        assertEquals(1, contarAuditoria(NotificacionService.ACCION_ESTADO));
        assertEquals(1, eventoWhatsAppRepository.count());
    }

    @Test
    void eventoDesconocidoYMessageIdDesconocidoSeIgnoranCon204() throws Exception {
        String desconocido = envelope("evt-unknown-1", "whatsapp.template.updated",
                Map.of("template", Map.of("id", "tpl_1")));
        assertEquals(204, postFirmado(desconocido).getResponse().getStatus());
        assertEquals(1, eventoWhatsAppRepository.count());
        assertEquals(0, contarNotificacionesPorEstado(0L, "PENDIENTE"));
        assertEquals(0, contarAuditoria(NotificacionService.ACCION_ESTADO));

        String msgDesconocido = mensajeActualizado(
                "evt-unknown-msg", "msg-que-no-existe", "wamid-x", "delivered", null, null);
        assertEquals(204, postFirmado(msgDesconocido).getResponse().getStatus());
        assertEquals(2, eventoWhatsAppRepository.count());
        assertEquals(0, contarAuditoria(NotificacionService.ACCION_ESTADO));
        assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM notificacion", Integer.class));
    }

    @Test
    void firmaInvalidaHeaderMalformadoTimestampViejoYBodyAlteradoDevuelven401SinCambios() throws Exception {
        EnvioBd envio = prepararNotificacionEnviada("987654323", "2026-12-21T11:30");
        byte[] cuerpoValido = bytes(mensajeActualizado(
                "evt-firma", envio.messageId(), "wamid-firma", "delivered", null, null));
        long ahora = reloj.instant().getEpochSecond();

        // Sin header.
        assertEquals(401, postRaw(cuerpoValido, null).getResponse().getStatus());
        // Header malformado.
        assertEquals(401, postRaw(cuerpoValido, "firma-mala").getResponse().getStatus());
        assertEquals(401, postRaw(cuerpoValido, "t=" + ahora).getResponse().getStatus());
        assertEquals(401, postRaw(cuerpoValido, "t=" + ahora + ",s=corta").getResponse().getStatus());
        // Secreto incorrecto.
        assertEquals(401, postRaw(cuerpoValido,
                FirmaWebhookYCloud.firmar(ahora, cuerpoValido, "secreto-incorrecto"))
                .getResponse().getStatus());
        // Firma válida de otro cuerpo (body alterado después de firmar).
        byte[] otroCuerpo = bytes(mensajeActualizado(
                "evt-firma", envio.messageId(), "wamid-firma", "read", null, null));
        assertEquals(401, postRaw(otroCuerpo, firmar(cuerpoValido, ahora)).getResponse().getStatus());
        // Timestamp fuera de tolerancia (±300 s).
        assertEquals(401, postRaw(cuerpoValido, firmar(cuerpoValido, ahora - 301)).getResponse().getStatus());
        assertEquals(401, postRaw(cuerpoValido, firmar(cuerpoValido, ahora + 301)).getResponse().getStatus());

        // Sin cambios ni evento persistido.
        assertEquals("ENVIADA", estadoPorClave(envio.clave()));
        assertEquals(0, contarAuditoria(NotificacionService.ACCION_ESTADO));
        assertEquals(0, eventoWhatsAppRepository.count());

        // En el límite exacto ±300 sí se acepta (y actualiza).
        assertEquals(204, postRaw(cuerpoValido, firmar(cuerpoValido, ahora - 300))
                .getResponse().getStatus());
        assertEquals("ENTREGADA", estadoPorClave(envio.clave()));
        assertEquals(1, contarAuditoria(NotificacionService.ACCION_ESTADO));
        assertEquals(1, eventoWhatsAppRepository.count());
    }

    @Test
    void duplicadoPorEventIdDevuelve204SinDobleEfecto() throws Exception {
        EnvioBd envio = prepararNotificacionEnviada("987654324", "2026-12-21T11:30");
        String delivered = mensajeActualizado(
                "evt-dup-1", envio.messageId(), "wamid-dup", "delivered", null, null);

        assertEquals(204, postFirmado(delivered).getResponse().getStatus());
        assertEquals("ENTREGADA", estadoPorClave(envio.clave()));
        assertEquals(1, contarAuditoria(NotificacionService.ACCION_ESTADO));
        assertEquals(1, eventoWhatsAppRepository.count());

        // Mismo event id otra vez: 204 sin reprocesar (aunque el payload cambie).
        assertEquals(204, postFirmado(delivered).getResponse().getStatus());
        String leidoMismoEvento = mensajeActualizado(
                "evt-dup-1", envio.messageId(), "wamid-dup", "read", null, null);
        assertEquals(204, postFirmado(leidoMismoEvento).getResponse().getStatus());
        assertEquals("ENTREGADA", estadoPorClave(envio.clave()));
        assertEquals(1, contarAuditoria(NotificacionService.ACCION_ESTADO));
        assertEquals(1, eventoWhatsAppRepository.count());
    }

    @Test
    void jsonInvalidoOEnvelopeSinIdNiTypeDevuelven400() throws Exception {
        assertEquals(400, postFirmado("{no es json").getResponse().getStatus());
        assertEquals(400, postFirmado("[]").getResponse().getStatus());
        assertEquals(400, postFirmado("\"texto\"").getResponse().getStatus());
        assertEquals(400, postFirmado("{\"type\":\"whatsapp.message.updated\"}").getResponse().getStatus());
        assertEquals(400, postFirmado("{\"id\":\"evt-sin-type\"}").getResponse().getStatus());
        assertEquals(400, postFirmado("{\"id\":\"\",\"type\":\"x\"}").getResponse().getStatus());
        assertEquals(400, postFirmado("{\"id\":\"   \",\"type\":\"x\"}").getResponse().getStatus());
        assertEquals(400, postFirmado("{\"id\":123,\"type\":\"x\"}").getResponse().getStatus());
        assertEquals(0, eventoWhatsAppRepository.count());
        assertEquals(0, contarAuditoria(NotificacionService.ACCION_ESTADO));
    }

    @Test
    void bodyMayorA256KBDevuelve413YElLimiteExactoSeAceptaParaParseo() throws Exception {
        byte[] grande = new byte[WhatsAppWebhookService.MAX_BYTES + 1];
        Arrays.fill(grande, (byte) ' ');
        assertEquals(413, postRaw(grande, firmar(grande, reloj.instant().getEpochSecond()))
                .getResponse().getStatus());
        assertEquals(0, eventoWhatsAppRepository.count());

        byte[] exacto = new byte[WhatsAppWebhookService.MAX_BYTES];
        Arrays.fill(exacto, (byte) ' ');
        assertEquals(400, postRaw(exacto, firmar(exacto, reloj.instant().getEpochSecond()))
                .getResponse().getStatus());
        assertEquals(0, eventoWhatsAppRepository.count());
    }

    @Test
    void inboundBajaStopYNoMasMarcanOptOutCancelanPendientesYAuditan() throws Exception {
        String[] telefonos = {"900000100", "900000101", "900000102"};
        String[] inicios = {"2026-12-21T16:00", "2026-12-21T16:30", "2026-12-21T17:00"};
        String[] mensajes = {" BAJA ", "stop", "No Más"};
        for (int i = 0; i < telefonos.length; i++) {
            long citaId = reservarYConfirmarComoDueno("Cliente " + i, telefonos[i], inicios[i]);
            assertEquals(2, contarNotificacionesPorEstado(citaId, "PENDIENTE"));
            long clienteId = clienteIdDeCita(citaId);

            String inbound = mensajeEntrante(
                    "evt-opt-out-" + i, "+51" + telefonos[i], "text", mensajes[i]);
            assertEquals(204, postFirmado(inbound).getResponse().getStatus());

            assertEquals(LocalDateTime.of(2026, 12, 21, 15, 10, 0), jdbcTemplate.queryForObject(
                    "SELECT opt_out_mensajes_en FROM cliente WHERE id = ?",
                    LocalDateTime.class, clienteId));
            assertEquals(0, contarNotificacionesPorEstado(citaId, "PENDIENTE"));
            assertEquals(0, notificacionService.despacharPendientes());
            assertEquals(0, fake.totalEnvios());
            assertEquals(i + 1, contarAuditoria(NotificacionService.ACCION_OPT_OUT));
            assertEquals("cliente", jdbcTemplate.queryForObject(
                    "SELECT entidad FROM auditoria WHERE accion = ? ORDER BY id DESC LIMIT 1",
                    String.class, NotificacionService.ACCION_OPT_OUT));
            assertEquals(clienteId, jdbcTemplate.queryForObject(
                    "SELECT entidad_id FROM auditoria WHERE accion = ? ORDER BY id DESC LIMIT 1",
                    Long.class, NotificacionService.ACCION_OPT_OUT));
            assertNull(jdbcTemplate.queryForObject(
                    "SELECT usuario_id FROM auditoria WHERE accion = ? ORDER BY id DESC LIMIT 1",
                    Long.class, NotificacionService.ACCION_OPT_OUT));
            assertFalse(datosAuditoria(NotificacionService.ACCION_OPT_OUT).contains("BAJA"));
            assertFalse(datosAuditoria(NotificacionService.ACCION_OPT_OUT).contains("STOP"));
            assertFalse(datosAuditoria(NotificacionService.ACCION_OPT_OUT).contains("NO MÁS"));
            assertFalse(datosAuditoria(NotificacionService.ACCION_OPT_OUT).contains(telefonos[i]));
        }
        assertEquals(3, eventoWhatsAppRepository.count());
    }

    @Test
    void inboundTextoNormalTipoNoTextoOTelefonoInvalidoSeIgnoran() throws Exception {
        long citaId = reservarYConfirmarComoDueno("Cliente Normal", "900000110", "2026-12-21T16:00");
        long clienteId = clienteIdDeCita(citaId);
        assertEquals(2, contarNotificacionesPorEstado(citaId, "PENDIENTE"));

        assertEquals(204, postFirmado(mensajeEntrante(
                "evt-inbound-normal", "+51900000110", "text", "Hola, quiero cambiar mi cita"))
                .getResponse().getStatus());
        assertEquals(204, postFirmado(mensajeEntrante(
                "evt-inbound-imagen", "+51900000110", "image", null))
                .getResponse().getStatus());
        assertEquals(204, postFirmado(mensajeEntrante(
                "evt-inbound-invalido", "12345", "text", "BAJA"))
                .getResponse().getStatus());
        assertEquals(204, postFirmado(mensajeEntrante(
                "evt-inbound-otro", "+51999999999", "text", "BAJA"))
                .getResponse().getStatus());

        assertNull(jdbcTemplate.queryForObject(
                "SELECT opt_out_mensajes_en FROM cliente WHERE id = ?",
                LocalDateTime.class, clienteId));
        assertEquals(2, contarNotificacionesPorEstado(citaId, "PENDIENTE"));
        assertEquals(0, contarAuditoria(NotificacionService.ACCION_OPT_OUT));
        assertEquals(4, eventoWhatsAppRepository.count());
    }

    @Test
    void rafagasDeWebhooksNoConsumenLosLimitesDeUsoPublicos() throws Exception {
        // El límite público de escrituras por IP es 20/10 min por defecto; 25 webhooks válidos
        // deben seguir respondiendo 204 (el webhook no usa LimitesPublicos).
        for (int i = 0; i < 25; i++) {
            String evento = envelope("evt-rafaga-" + i, "evento.desconocido." + i, null);
            assertEquals(204, postFirmado(evento).getResponse().getStatus(),
                    "webhook " + i + " no debe recibir 429");
        }
        assertEquals(25, eventoWhatsAppRepository.count());
        assertNotEquals(0, eventoWhatsAppRepository.count());
        // Una reserva pública normal sigue funcionando después de la ráfaga.
        assertEquals(201, reservarConClienteVerificado(
                "Cliente Ráfaga", "900000120", "2026-12-21T16:00").getResponse().getStatus());
    }
}
