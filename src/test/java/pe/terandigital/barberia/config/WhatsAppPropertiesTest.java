package pe.terandigital.barberia.config;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Valida defaults, validación de credenciales y fallo rápido de las propiedades de WhatsApp. */
class WhatsAppPropertiesTest {

    private static WhatsAppProperties props(
            boolean habilitado,
            Boolean verificacionHabilitada,
            String proveedor,
            String apiKey,
            String fromPhone,
            String baseUrl,
            String webhookSecret,
            String otpPepper,
            String idioma,
            String plantillaVerificacion,
            String plantillaConfirmacion,
            String plantillaRecordatorio24h,
            String plantillaRecordatorio2h,
            Boolean botonUrlHabilitado) {
        return new WhatsAppProperties(
                habilitado, verificacionHabilitada, proveedor, apiKey, fromPhone, baseUrl,
                webhookSecret, otpPepper, idioma, plantillaVerificacion, plantillaConfirmacion,
                plantillaRecordatorio24h, plantillaRecordatorio2h, botonUrlHabilitado);
    }

    @Test
    void deshabilitadoNoExigeCredencialesYAplicaLosDefaults() {
        WhatsAppProperties p = props(false, null, null, "", "", null, null, "", null, null, null, null, null, null);
        assertFalse(p.activo());
        assertFalse(p.verificacionActiva());
        assertEquals("ycloud", p.proveedor());
        assertEquals("https://api.ycloud.com/v2", p.baseUrl());
        assertEquals("es_PE", p.idioma());
        assertEquals("verificacion_telefono", p.plantillaVerificacion());
        assertEquals("confirmacion_cita", p.plantillaConfirmacion());
        assertEquals("recordatorio_cita_24h", p.plantillaRecordatorio24h());
        assertEquals("recordatorio_cita_2h", p.plantillaRecordatorio2h());
        assertTrue(p.botonUrlActivo());
    }

    @Test
    void habilitadoSinCredencialesFallaRapidoConMensajeClaro() {
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> props(
                true, true, "ycloud", "", "", "https://api.ycloud.com/v2/", "",
                "   ", "es_PE", null, null, null, null, true));
        assertTrue(ex.getMessage().contains("YCLOUD_API_KEY"));
        assertTrue(ex.getMessage().contains("YCLOUD_FROM_PHONE"));
        assertTrue(ex.getMessage().contains("YCLOUD_WEBHOOK_SECRET"));
        assertTrue(ex.getMessage().contains("WHATSAPP_OTP_PEPPER"));
    }

    @Test
    void habilitadoValidaFormatoE164DelRemitenteYNormalizaBaseUrl() {
        WhatsAppProperties p = props(true, false, "ycloud", " api-key-ficticia ",
                "+51912559429", "https://api.ycloud.test/v2///", " secreto ",
                " pepper ", null, null, null, null, null, false);
        assertTrue(p.activo());
        assertFalse(p.verificacionActiva(), "el sub-interruptor apaga la verificación con el maestro activo");
        assertFalse(p.botonUrlActivo());
        assertEquals("api-key-ficticia", p.apiKey());
        assertEquals("secreto", p.webhookSecret());
        assertEquals("https://api.ycloud.test/v2", p.baseUrl());
        assertEquals("es_PE", p.idioma());

        IllegalStateException formato = assertThrows(IllegalStateException.class, () -> props(
                true, true, "ycloud", "api-key-ficticia", "51912559429",
                "https://api.ycloud.test/v2", "secreto", "pepper", null, null, null, null, null, null));
        assertTrue(formato.getMessage().contains("E.164"));
    }

    @Test
    void verificacionActivaRequiereMaestroYSubInterruptor() {
        WhatsAppProperties ambos = props(true, true, "ycloud", "api-key", "+51912559429",
                "https://api.ycloud.com/v2", "secreto", "pepper", null, null, null, null, null, null);
        assertTrue(ambos.verificacionActiva());
        WhatsAppProperties subApagado = props(true, false, "ycloud", "api-key", "+51912559429",
                "https://api.ycloud.com/v2", "secreto", "pepper", null, null, null, null, null, null);
        assertFalse(subApagado.verificacionActiva());
        WhatsAppProperties maestroApagado = props(false, true, "ycloud", "api-key", "+51912559429",
                "https://api.ycloud.com/v2", "secreto", "pepper", null, null, null, null, null, null);
        assertFalse(maestroApagado.verificacionActiva());
    }

    @Test
    void habilitadoConCredencialesCompletasNoFalla() {
        assertDoesNotThrow(() -> props(true, null, "ycloud", "api-key", "+51912559429",
                "https://api.ycloud.com/v2", "secreto", "pepper", null, null, null, null, null, null));
    }
}
