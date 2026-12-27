package pe.terandigital.barberia.model;

/** Estados de una notificación de WhatsApp en el outbox. */
public enum EstadoNotificacion {
    PENDIENTE,
    ENVIANDO,
    ENVIADA,
    ENTREGADA,
    LEIDA,
    FALLIDA,
    CANCELADA
}
