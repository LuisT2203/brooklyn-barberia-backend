package pe.terandigital.barberia.service.whatsapp;

/**
 * Error controlado al enviar una plantilla por el proveedor. {@code motivo} es un código corto
 * y seguro para auditoría (p. ej. {@code HTTP_500} o {@code RED}); nunca incluye el cuerpo de la
 * petición, el código OTP, tokens ni la API key.
 */
public class ErrorEnvioWhatsAppException extends RuntimeException {

    private final String motivo;

    public ErrorEnvioWhatsAppException(String motivo, String mensaje) {
        super(mensaje);
        this.motivo = motivo;
    }

    public String getMotivo() {
        return motivo;
    }
}
