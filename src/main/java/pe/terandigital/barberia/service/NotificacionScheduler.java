package pe.terandigital.barberia.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Disparador periódico del despacho de notificaciones de WhatsApp (cada 30 s por defecto,
 * configurable con {@code app.whatsapp.despacho-intervalo-ms} y
 * {@code app.whatsapp.despacho-inicial-ms}). No se registra en el perfil {@code test}: las
 * pruebas llaman directamente a {@link NotificacionService#despacharPendientes()}.
 */
@Component
@Profile("!test")
public class NotificacionScheduler {

    private static final Logger log = LoggerFactory.getLogger(NotificacionScheduler.class);

    private final NotificacionService notificacionService;

    public NotificacionScheduler(NotificacionService notificacionService) {
        this.notificacionService = notificacionService;
    }

    @Scheduled(
            fixedDelayString = "${app.whatsapp.despacho-intervalo-ms:30000}",
            initialDelayString = "${app.whatsapp.despacho-inicial-ms:60000}")
    public void despacharPendientes() {
        try {
            int procesadas = notificacionService.despacharPendientes();
            if (procesadas > 0) {
                log.info("Despacho de notificaciones WhatsApp: {} notificación(es) procesada(s)", procesadas);
            }
        } catch (RuntimeException ex) {
            log.error("Falló el job de despacho de notificaciones WhatsApp", ex);
        }
    }
}
