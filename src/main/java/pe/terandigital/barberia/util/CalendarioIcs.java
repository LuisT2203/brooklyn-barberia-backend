package pe.terandigital.barberia.util;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.model.EstadoCita;

import pe.terandigital.barberia.model.Servicio;
/**
 * Genera un archivo iCalendar (.ics) con un VEVENT para una cita (RFC 5545): fechas en UTC,
 * líneas con CRLF, texto escapado y plegado a 75 octetos. No incluye el teléfono del cliente.
 */
public final class CalendarioIcs {

    private static final DateTimeFormatter FORMATO_UTC =
            DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);

    public record Resultado(String contenido, String nombreArchivo) {
    }

    private CalendarioIcs() {
    }

    public static Resultado generar(Cita cita, ZoneId zona, Instant ahora) {
        return generar(cita, zona, ahora, null);
    }

    public static Resultado generar(Cita cita, ZoneId zona, Instant ahora, String urlGestion) {
        String slug = cita.getNegocio().getSlug();
        String uidBase = cita.getGestionToken() != null ? cita.getGestionToken() : "cita-" + cita.getId();
        String estado = switch (cita.getEstado()) {
            case PENDIENTE -> "TENTATIVE";
            case CONFIRMADA, EN_ATENCION, COMPLETADA -> "CONFIRMED";
            default -> "CANCELLED";
        };
        String descripcion = cita.getEstado() == EstadoCita.PENDIENTE
                ? "Reserva pendiente de confirmación del negocio. Servicio: "
                        + cita.getServicioNombre() + " con " + cita.getBarbero().getNombre()
                        + ". Llega 5 minutos antes."
                : "Servicio: " + cita.getServicioNombre() + " con " + cita.getBarbero().getNombre()
                        + ". Estado: " + cita.getEstado() + ". Llega 5 minutos antes.";
        String enlace = urlGestion == null ? null : urlGestion.trim();
        if (enlace != null && !enlace.isEmpty()) {
            descripcion += "\nGestioná tu cita (reprogramar o cancelar): " + enlace;
        }

        StringBuilder sb = new StringBuilder();
        agregar(sb, "BEGIN:VCALENDAR");
        agregar(sb, "VERSION:2.0");
        agregar(sb, "PRODID:-//Barberia//Reserva de cita//ES");
        agregar(sb, "CALSCALE:GREGORIAN");
        agregar(sb, "METHOD:PUBLISH");
        agregar(sb, "BEGIN:VEVENT");
        agregar(sb, "UID:" + uidBase + "@" + slug);
        agregar(sb, "DTSTAMP:" + FORMATO_UTC.format(ahora));
        agregar(sb, "DTSTART:" + FORMATO_UTC.format(cita.getInicio()));
        agregar(sb, "DTEND:" + FORMATO_UTC.format(cita.getFin()));
        agregar(sb, "SUMMARY:" + escapar(cita.getServicioNombre() + " en " + cita.getNegocio().getNombre()));
        agregar(sb, "LOCATION:" + escapar(cita.getNegocio().getDireccion()));
        agregar(sb, "DESCRIPTION:" + escapar(descripcion));
        if (enlace != null && !enlace.isEmpty()) {
            agregar(sb, "URL:" + enlace);
        }
        agregar(sb, "STATUS:" + estado);
        agregar(sb, "END:VEVENT");
        agregar(sb, "END:VCALENDAR");

        String fechaLocal = TiempoNegocio.aLocal(cita.getInicio(), zona).toLocalDate().toString();
        return new Resultado(sb.toString(), "cita-" + slug + "-" + fechaLocal + ".ics");
    }

    private static void agregar(StringBuilder sb, String linea) {
        sb.append(plegar(linea)).append("\r\n");
    }

    /** Escapa un valor TEXT de iCalendar (barra invertida, punto y coma, coma y salto de línea). */
    public static String escapar(String texto) {
        if (texto == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(texto.length() + 8);
        for (int i = 0; i < texto.length(); i++) {
            char c = texto.charAt(i);
            switch (c) {
                case '\\' -> sb.append("\\\\");
                case ';' -> sb.append("\\;");
                case ',' -> sb.append("\\,");
                case '\r' -> {
                    // se ignora; el salto se representa con \n
                }
                case '\n' -> sb.append("\\n");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }

    /** Pliega una línea en varias de como máximo 75 octetos UTF-8 (continuación con espacio). */
    public static String plegar(String linea) {
        if (linea == null) {
            return "";
        }
        if (linea.getBytes(StandardCharsets.UTF_8).length <= 75) {
            return linea;
        }
        StringBuilder sb = new StringBuilder(linea.length() + 16);
        int bytesLinea = 0;
        int i = 0;
        while (i < linea.length()) {
            int codePoint = linea.codePointAt(i);
            int bytes = new String(Character.toChars(codePoint)).getBytes(StandardCharsets.UTF_8).length;
            if (bytesLinea + bytes > 75) {
                sb.append("\r\n ");
                bytesLinea = 1;
            }
            sb.appendCodePoint(codePoint);
            bytesLinea += bytes;
            i += Character.charCount(codePoint);
        }
        return sb.toString();
    }
}
