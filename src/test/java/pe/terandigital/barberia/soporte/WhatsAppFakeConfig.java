package pe.terandigital.barberia.soporte;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Configuración de pruebas (clase en src/test, nunca en el jar de producción) que registra el
 * proveedor falso de WhatsApp cuando {@code app.whatsapp.proveedor=fake}. El escaneo de
 * componentes de la aplicación de pruebas la detecta automáticamente.
 */
@Configuration
public class WhatsAppFakeConfig {

    @Bean
    @ConditionalOnProperty(prefix = "app.whatsapp", name = "proveedor", havingValue = "fake")
    public ProveedorWhatsAppFalso proveedorWhatsAppFalso() {
        return new ProveedorWhatsAppFalso();
    }
}
