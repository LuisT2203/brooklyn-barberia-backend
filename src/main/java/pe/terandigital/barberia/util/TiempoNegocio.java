package pe.terandigital.barberia.util;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * Conversión entre la hora local del negocio (la que ve el dueño en la API y en la UI) y UTC
 * (lo que se guarda en la base). La zona sale de {@code negocio.zona_horaria}.
 */
public final class TiempoNegocio {

    private TiempoNegocio() {
    }

    public static ZoneId zona(String zonaHoraria) {
        if (zonaHoraria == null || zonaHoraria.isBlank()) {
            return ZoneId.of("America/Lima");
        }
        return ZoneId.of(zonaHoraria);
    }

    public static Instant aUtc(LocalDateTime local, ZoneId zona) {
        return local.atZone(zona).toInstant();
    }

    public static LocalDateTime aLocal(Instant utc, ZoneId zona) {
        return LocalDateTime.ofInstant(utc, zona);
    }
}
