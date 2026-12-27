package pe.terandigital.barberia.soporte;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Configuración de pruebas (solo src/test) que registra el verificador Turnstile falso cuando
 * {@code app.publico.turnstile.verificador=fake}; en producción se usa el verificador real.
 */
@Configuration
public class TurnstileFakeConfig {

    @Bean
    @ConditionalOnProperty(prefix = "app.publico.turnstile", name = "verificador", havingValue = "fake")
    public VerificadorTurnstileFalso verificadorTurnstileFalso() {
        return new VerificadorTurnstileFalso();
    }
}
