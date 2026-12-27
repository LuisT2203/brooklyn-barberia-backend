package pe.terandigital.barberia.service.whatsapp;

/**
 * Contrato del proveedor de mensajes de WhatsApp. La lógica de negocio depende solo de esta
 * interfaz: en producción la implementa {@link YCloudWhatsAppClient} y en pruebas un cliente
 * falso en memoria.
 */
public interface ProveedorWhatsApp {

    ResultadoEnvioWhatsApp enviarPlantilla(EnvioPlantillaWhatsApp envio);
}
