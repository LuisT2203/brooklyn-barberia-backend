package pe.terandigital.barberia.model;

/** Estados posibles de una cita. "Aún no llega" no es estado: es la marca aviso_no_llega_en. */
public enum EstadoCita {
    PENDIENTE,
    CONFIRMADA,
    EN_ATENCION,
    COMPLETADA,
    NO_ASISTIO,
    CANCELADA,
    EXPIRADA
}
