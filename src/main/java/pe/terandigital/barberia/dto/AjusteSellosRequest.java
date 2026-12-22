package pe.terandigital.barberia.dto;

/** Ajuste manual de sellos del dueño: delta entero distinto de 0 (|delta| <= 100) y motivo 3–200. */
public record AjusteSellosRequest(
        Integer delta,
        String motivo) {
}
