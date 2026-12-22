package pe.terandigital.barberia.dto;

/** Cancelación pública por token: motivo opcional del cliente (máximo 150 caracteres). */
public record CancelarPublicoRequest(String motivo) {
}
