package pe.terandigital.barberia.config;

import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuración del módulo de WhatsApp (YCloud). Las credenciales viven solo en variables de
 * entorno o propiedades; nunca tienen valores reales en el repositorio.
 *
 * <p>Con {@code habilitado=false} el arranque no exige credenciales y el sistema se comporta
 * igual que antes de WhatsApp. Con {@code habilitado=true} se exige API key, número emisor
 * E.164 y pepper del OTP para fallar rápido si falta alguno. Con el maestro activo también se
 * exige {@code YCLOUD_WEBHOOK_SECRET} para firmar/validar el webhook. La verificación de
 * teléfono solo aplica si el interruptor maestro y {@code verificacion-habilitada} están activos.
 */
@ConfigurationProperties(prefix = "app.whatsapp")
public record WhatsAppProperties(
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

    public WhatsAppProperties {
        proveedor = textoOProveedor(proveedor, "ycloud");
        baseUrl = quitarBarraFinal(textoOProveedor(baseUrl, "https://api.ycloud.com/v2"));
        idioma = textoOProveedor(idioma, "es_PE");
        plantillaVerificacion = textoOProveedor(plantillaVerificacion, "verificacion_telefono");
        plantillaConfirmacion = textoOProveedor(plantillaConfirmacion, "confirmacion_cita");
        plantillaRecordatorio24h = textoOProveedor(plantillaRecordatorio24h, "recordatorio_cita_24h");
        plantillaRecordatorio2h = textoOProveedor(plantillaRecordatorio2h, "recordatorio_cita_2h");
        apiKey = apiKey == null ? "" : apiKey.trim();
        fromPhone = fromPhone == null ? "" : fromPhone.trim();
        webhookSecret = webhookSecret == null ? "" : webhookSecret.trim();
        otpPepper = otpPepper == null ? "" : otpPepper.trim();

        if (habilitado) {
            List<String> faltan = new ArrayList<>();
            if (apiKey.isEmpty()) {
                faltan.add("YCLOUD_API_KEY");
            }
            if (fromPhone.isEmpty()) {
                faltan.add("YCLOUD_FROM_PHONE");
            }
            if (webhookSecret.isEmpty()) {
                faltan.add("YCLOUD_WEBHOOK_SECRET");
            }
            if (otpPepper.isEmpty()) {
                faltan.add("WHATSAPP_OTP_PEPPER");
            }
            if (!faltan.isEmpty()) {
                throw new IllegalStateException(
                        "WhatsApp está habilitado (WHATSAPP_ENABLED=true) pero faltan variables obligatorias: "
                                + String.join(", ", faltan));
            }
            if (!fromPhone.matches("^\\+[1-9]\\d{7,14}$")) {
                throw new IllegalStateException(
                        "YCLOUD_FROM_PHONE debe ser un número en formato E.164 (por ejemplo +51912559429)");
            }
        }
    }

    /** Interruptor maestro activo: sin él no hay envíos ni verificación. */
    public boolean activo() {
        return habilitado;
    }

    /** Verificación de teléfono activa: requiere el interruptor maestro y el sub-interruptor. */
    public boolean verificacionActiva() {
        return habilitado && !Boolean.FALSE.equals(verificacionHabilitada);
    }

    /**
     * El componente de botón URL se incluye por defecto en plantillas Utility que reciben
     * sufijo; el botón Copy code de las plantillas Authentication (envío directo OTP) no
     * depende de este flag.
     */
    public boolean botonUrlActivo() {
        return !Boolean.FALSE.equals(botonUrlHabilitado);
    }

    private static String textoOProveedor(String valor, String defecto) {
        return valor == null || valor.isBlank() ? defecto : valor.trim();
    }

    private static String quitarBarraFinal(String url) {
        String resultado = url;
        while (resultado.endsWith("/")) {
            resultado = resultado.substring(0, resultado.length() - 1);
        }
        return resultado;
    }
}
