package pe.terandigital.barberia.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Disparador periódico de la expiración de reservas PENDIENTE (cada 60 s por defecto,
 * configurable con {@code app.publico.expiracion-intervalo-ms}). No se registra en el perfil
 * {@code test}: las pruebas llaman directamente a {@link ExpiracionCitasService}.
 */
@Component
@Profile("!test")
public class ExpiracionCitasScheduler {

    private static final Logger log = LoggerFactory.getLogger(ExpiracionCitasScheduler.class);

    private final ExpiracionCitasService expiracionCitasService;

    public ExpiracionCitasScheduler(ExpiracionCitasService expiracionCitasService) {
        this.expiracionCitasService = expiracionCitasService;
    }

    @Scheduled(
            fixedDelayString = "${app.publico.expiracion-intervalo-ms:60000}",
            initialDelayString = "${app.publico.expiracion-inicial-ms:60000}")
    public void expirarVencidas() {
        try {
            int expiradas = expiracionCitasService.expirarVencidas();
            if (expiradas > 0) {
                log.info("Expiracion de reservas: {} cita(s) PENDIENTE vencida(s) pasaron a EXPIRADA", expiradas);
            }
        } catch (RuntimeException ex) {
            log.error("Fallo el job de expiracion de reservas publicas", ex);
        }
    }
}
