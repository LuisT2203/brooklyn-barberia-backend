package pe.terandigital.barberia.whatsapp;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import pe.terandigital.barberia.service.whatsapp.YCloudWhatsAppClient;

/**
 * Regresión del arranque con la configuración de producción de YCloud: el bean
 * {@link YCloudWhatsAppClient} debe instanciarse cuando {@code app.whatsapp.proveedor=ycloud}
 * (sin {@code @Autowired} en su constructor público Spring no sabe cuál usar y falla).
 */
@SpringBootTest(properties = "app.whatsapp.proveedor=ycloud")
@ActiveProfiles("test")
class YCloudWhatsAppClientContextoIntegracionTest {

    @Autowired
    private YCloudWhatsAppClient yCloudWhatsAppClient;

    @Test
    void contextoConProveedorYcloudInstanciaElCliente() {
        assertNotNull(yCloudWhatsAppClient);
        assertTrue(yCloudWhatsAppClient.construirUrl(false).endsWith("/whatsapp/messages"));
    }
}
