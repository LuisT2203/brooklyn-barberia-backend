package pe.terandigital.barberia.service.whatsapp;

/** Resultado del procesamiento de un webhook de YCloud, traducido a status HTTP en el controller. */
public enum ResultadoWebhook {
    DESHABILITADO,
    DEMASIADO_GRANDE,
    FIRMA_INVALIDA,
    SOLICITUD_INVALIDA,
    PROCESADO,
    DUPLICADO,
    IGNORADO,
    ERROR_PERSISTENCIA
}
