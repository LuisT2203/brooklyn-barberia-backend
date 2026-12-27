package pe.terandigital.barberia.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pe.terandigital.barberia.service.whatsapp.ResultadoWebhook;
import pe.terandigital.barberia.service.whatsapp.WhatsAppWebhookService;

/**
 * Webhook público de YCloud. Queda bajo {@code /api/publico/**} (permitAll sin CSRF) y no usa
 * los límites de uso públicos para que YCloud pueda enviar ráfagas sin recibir 429.
 *
 * <p>URL pública: {@code https://brooklyn.terandigital.com/api/publico/whatsapp/webhook}.
 * Status: 404 feature deshabilitada, 401 firma inválida, 413 body &gt; 256 KB, 400 JSON
 * inválido o envelope sin id/type, 204 aceptado/duplicado/ignorado, 503 error de persistencia.
 */
@RestController
@RequestMapping("/api/publico/whatsapp")
public class WhatsAppWebhookController {

    private final WhatsAppWebhookService webhookService;

    public WhatsAppWebhookController(WhatsAppWebhookService webhookService) {
        this.webhookService = webhookService;
    }

    @PostMapping("/webhook")
    public ResponseEntity<Void> webhook(
            @RequestHeader(value = "YCloud-Signature", required = false) String firma,
            @RequestBody(required = false) byte[] cuerpo) {
        ResultadoWebhook resultado = webhookService.recibir(cuerpo, firma);
        return switch (resultado) {
            case DESHABILITADO -> ResponseEntity.status(404).build();
            case DEMASIADO_GRANDE -> ResponseEntity.status(413).build();
            case FIRMA_INVALIDA -> ResponseEntity.status(401).build();
            case SOLICITUD_INVALIDA -> ResponseEntity.status(400).build();
            case PROCESADO, DUPLICADO, IGNORADO -> ResponseEntity.noContent().build();
            case ERROR_PERSISTENCIA -> ResponseEntity.status(503).build();
        };
    }
}
