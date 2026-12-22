package pe.terandigital.barberia.dto;

/** Canje de premio del dueño; la nota es opcional y se agrega al motivo del evento CANJE. */
public record CanjearRequest(
        String motivo) {
}
