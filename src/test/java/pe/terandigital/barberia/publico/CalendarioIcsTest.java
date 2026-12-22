package pe.terandigital.barberia.publico;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

import org.junit.jupiter.api.Test;

import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.model.EstadoCita;
import pe.terandigital.barberia.model.OrigenCita;
import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.model.Servicio;

import pe.terandigital.barberia.util.CalendarioIcs;
/** Generación de .ics: escape de texto, plegado a 75 octetos y VEVENT en UTC. */
class CalendarioIcsTest {

    private static final ZoneId LIMA = ZoneId.of("America/Lima");
    private static final Instant AHORA = Instant.parse("2026-12-21T15:10:00Z");

    private Cita citaDePrueba(EstadoCita estado) {
        Negocio negocio = new Negocio(
                "brooklyn",
                "Brooklyn Barbería 2.0",
                "Jr. Castilla 893, Magdalena del Mar, Lima",
                "+51912559429",
                "#C8FF3D");
        Barbero barbero = new Barbero(negocio, "Leo", null, true, 1);
        Servicio servicio = new Servicio(
                negocio, "Corte + barba", "Corte y barba", new BigDecimal("40.00"), 50, null, null, true, 1);
        Cliente cliente = new Cliente(negocio, "+51987654321", "Ana Pérez", null);
        // Lunes 21/12/2026 16:00–16:50 en Lima = 21:00–21:50 UTC.
        Instant inicio = LocalDateTime.of(2026, 12, 21, 16, 0).atZone(LIMA).toInstant();
        Instant fin = LocalDateTime.of(2026, 12, 21, 16, 50).atZone(LIMA).toInstant();
        Cita cita = new Cita(
                negocio,
                cliente,
                barbero,
                servicio,
                inicio,
                fin,
                estado,
                OrigenCita.PUBLICA,
                "Corte + barba",
                new BigDecimal("40.00"),
                50,
                AHORA);
        cita.setGestionToken("abcDEF123_-xyzABCdef123_-xyzABCdef123_-xyzAB");
        cita.setRetencionHasta(AHORA.plusSeconds(15 * 60));
        return cita;
    }

    @Test
    void generaVeventEnUtcConDatosDelNegocioYSinTelefono() {
        CalendarioIcs.Resultado resultado = CalendarioIcs.generar(
                citaDePrueba(EstadoCita.PENDIENTE), LIMA, AHORA);
        String ics = resultado.contenido();

        assertEquals("cita-brooklyn-2026-12-21.ics", resultado.nombreArchivo());
        assertTrue(ics.startsWith("BEGIN:VCALENDAR\r\n"));
        assertTrue(ics.endsWith("END:VCALENDAR\r\n"));
        assertFalse(ics.replace("\r\n", "").contains("\n"), "solo debe usar CRLF");
        assertTrue(ics.contains("BEGIN:VEVENT\r\n"));
        assertTrue(ics.contains("UID:abcDEF123_-xyzABCdef123_-xyzABCdef123_-xyzAB@brooklyn\r\n"));
        assertTrue(ics.contains("DTSTAMP:20261221T151000Z\r\n"));
        assertTrue(ics.contains("DTSTART:20261221T210000Z\r\n"));
        assertTrue(ics.contains("DTEND:20261221T215000Z\r\n"));
        assertTrue(ics.contains("SUMMARY:Corte + barba en Brooklyn Barbería 2.0\r\n"));
        assertTrue(ics.contains("LOCATION:Jr. Castilla 893\\, Magdalena del Mar\\, Lima\r\n"));
        assertTrue(ics.contains("STATUS:TENTATIVE\r\n"));
        assertFalse(ics.contains("987654321"), "el .ics nunca incluye el teléfono del cliente");

        for (String linea : ics.split("\r\n")) {
            assertTrue(linea.getBytes(StandardCharsets.UTF_8).length <= 75,
                    "línea iCalendar demasiado larga: " + linea);
        }
    }

    @Test
    void mapeaEstadosYEstadoConfirmada() {
        String ics = CalendarioIcs.generar(citaDePrueba(EstadoCita.CONFIRMADA), LIMA, AHORA).contenido();
        assertTrue(ics.contains("STATUS:CONFIRMED\r\n"));
        String cancelada = CalendarioIcs.generar(citaDePrueba(EstadoCita.CANCELADA), LIMA, AHORA).contenido();
        assertTrue(cancelada.contains("STATUS:CANCELLED\r\n"));
    }

    @Test
    void incluyeUrlDeGestionYLaMuestraEnLaDescripcionCuandoSeProporciona() {
        String url = "https://brooklyn.pe/b/brooklyn/cita/abcDEF123_-xyzABCdef123_-xyzABCdef123_-xyzAB";
        String ics = CalendarioIcs.generar(
                citaDePrueba(EstadoCita.PENDIENTE), LIMA, AHORA, url).contenido();
        String desplegado = ics.replace("\r\n ", "");
        assertTrue(desplegado.contains("URL:" + url + "\r\n"));
        assertTrue(desplegado.contains("Gestioná tu cita (reprogramar o cancelar): " + url));
        for (String linea : ics.split("\r\n")) {
            assertTrue(linea.getBytes(StandardCharsets.UTF_8).length <= 75,
                    "línea iCalendar demasiado larga: " + linea);
        }
    }

    @Test
    void escapaTextoYPlegaLineasLargasRespetandoOctetosUtf8() {
        assertEquals("a\\\\b\\;c\\,d\\ne", CalendarioIcs.escapar("a\\b;c,d\ne"));
        assertEquals("sin cambios", CalendarioIcs.escapar("sin cambios"));
        assertEquals("", CalendarioIcs.escapar(null));

        String larga = "DESCRIPTION:" + "ñ".repeat(80) + " fin";
        String plegada = CalendarioIcs.plegar(larga);
        String[] lineas = plegada.split("\r\n");
        assertTrue(lineas.length > 1);
        for (String linea : lineas) {
            assertTrue(linea.getBytes(StandardCharsets.UTF_8).length <= 75);
        }
        assertTrue(lineas[1].startsWith(" "));
        StringBuilder reconstruida = new StringBuilder(lineas[0]);
        for (int i = 1; i < lineas.length; i++) {
            reconstruida.append(lineas[i].substring(1));
        }
        assertEquals(larga, reconstruida.toString());
    }
}
