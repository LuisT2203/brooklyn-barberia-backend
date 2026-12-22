package pe.terandigital.barberia.dto;

import java.time.LocalDateTime;

/** Reprogramación pública por token: nueva fecha-hora local del negocio sin offset. */
public record ReprogramarPublicoRequest(LocalDateTime inicio) {
}
