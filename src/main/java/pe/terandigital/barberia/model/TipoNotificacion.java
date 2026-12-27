package pe.terandigital.barberia.model;

/** Tipos de aviso de WhatsApp del outbox de citas. */
public enum TipoNotificacion {
    CONFIRMACION,
    RECORDATORIO_24H,
    RECORDATORIO_2H,
    AVISO_REPROGRAMACION,
    AVISO_CANCELACION
}
