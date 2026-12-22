package pe.terandigital.barberia.soporte;

import java.time.Instant;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Reloj mutable compartido por las pruebas de la reserva pública: lunes 21/12/2026 10:10 en
 * Lima (UTC-5). Cada prueba lo reinicia a {@link #BASE} antes de empezar.
 */
@TestConfiguration(proxyBeanMethods = false)
public class RelojMutableConfig {

    /** Lunes 2026-12-21 10:10:00 en America/Lima = 15:10:00 UTC. */
    public static final Instant BASE = Instant.parse("2026-12-21T15:10:00Z");

    @Bean
    @Primary
    public MutableClock relojMutable() {
        return new MutableClock(BASE);
    }
}
