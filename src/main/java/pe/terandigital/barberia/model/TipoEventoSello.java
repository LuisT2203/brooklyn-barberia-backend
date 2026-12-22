package pe.terandigital.barberia.model;

/** Tipos de movimiento de la tarjeta de fidelidad (historial inmutable). */
public enum TipoEventoSello {
    /** +1 automático al finalizar una cita (único por cita_id). */
    SELLO_CITA,
    /** +1 cuando el dueño o un barbero registra una visita sin cita. */
    VISITA_LOCAL,
    /** Ajuste manual del dueño (+/-N con motivo obligatorio). */
    AJUSTE,
    /** Canje del premio por el dueño (-sellos_requeridos). */
    CANJE
}
