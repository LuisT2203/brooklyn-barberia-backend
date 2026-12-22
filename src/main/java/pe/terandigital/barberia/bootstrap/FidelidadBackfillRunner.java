package pe.terandigital.barberia.bootstrap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import pe.terandigital.barberia.service.FidelidadBackfillService;
/**
 * Ejecuta el backfill idempotente de fidelidad al iniciar (antes del seed demo y de atender
 * tráfico normal). No imprime tokens ni códigos en los logs.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class FidelidadBackfillRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(FidelidadBackfillRunner.class);

    private final FidelidadBackfillService backfillService;

    public FidelidadBackfillRunner(FidelidadBackfillService backfillService) {
        this.backfillService = backfillService;
    }

    @Override
    public void run(ApplicationArguments args) {
        FidelidadBackfillService.Resultado resultado = backfillService.ejecutarBackfill();
        if (resultado.total() > 0) {
            log.info(
                    "Backfill de fidelidad: {} configuraciones, {} tarjetas completadas, {} sellos históricos",
                    resultado.configuracionesCreadas(),
                    resultado.tarjetasCompletadas(),
                    resultado.sellosHistoricosCreados());
        }
    }
}
