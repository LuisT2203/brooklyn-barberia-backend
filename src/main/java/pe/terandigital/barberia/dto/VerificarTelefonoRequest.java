package pe.terandigital.barberia.dto;

/**
 * Verificación del teléfono de una cita mediante el código OTP enviado por WhatsApp.
 * El código tiene 6 dígitos; la validación de formato y vigencia se hace en el servicio para
 * responder siempre un error genérico sin revelar si el teléfono o el código existen.
 */
public record VerificarTelefonoRequest(String codigo) {
}
