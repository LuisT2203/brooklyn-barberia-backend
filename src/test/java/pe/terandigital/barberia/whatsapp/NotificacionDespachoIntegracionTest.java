package pe.terandigital.barberia.whatsapp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;

import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.RelojMutableConfig;
import pe.terandigital.barberia.service.NotificacionService;
import pe.terandigital.barberia.service.whatsapp.EnvioPlantillaWhatsApp;

/**
 * Despacho del outbox con proveedor falso: orden y contenido de plantillas/botón, idempotencia,
 * reintentos con backoff 5/15 min y FALLIDA al tercero, opt-out y revalidación de cita/estado.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(RelojMutableConfig.class)
class NotificacionDespachoIntegracionTest extends NotificacionBaseIntegracionTest {

    private static final String INICIO_LEJANO = "2026-12-23T12:00";
    private static final String INICIO_CERCANO = "2026-12-21T11:30";
    private static final String INICIO_TARDE = "2026-12-21T16:00";

    @Test
    void despachaConfirmacionYRecordatoriosEnOrdenConParametrosYBoton() throws Exception {
        long citaId = reservarYConfirmarComoDueno("Ana Pérez", "987654321", INICIO_LEJANO);
        String token = jdbcTemplate.queryForObject(
                "SELECT gestion_token FROM cita WHERE id = ?", String.class, citaId);
        String claveConfirmacion = "CONFIRMACION:" + citaId;
        long inicioEpoch = utc(INICIO_LEJANO).getEpochSecond();
        String clave24 = "RECORDATORIO_24H:" + citaId + ":" + inicioEpoch;
        String clave2 = "RECORDATORIO_2H:" + citaId + ":" + inicioEpoch;
        List<String> parametros = List.of(
                "Ana Pérez", "Brooklyn Barbería 2.0", "Corte clásico", "23/12/2026 12:00", "Leo");

        // A las 10:10 Lima solo está vencida la confirmación programada para ahora.
        assertEquals(1, notificacionService.despacharPendientes());
        assertEquals(1, fake.totalEnvios());
        EnvioPlantillaWhatsApp envioConfirmacion = fake.ultimoEnvio();
        assertEquals("confirmacion_cita", envioConfirmacion.plantilla());
        assertEquals("+51987654321", envioConfirmacion.telefonoE164());
        assertEquals(parametros, envioConfirmacion.parametrosCuerpo());
        assertEquals(token, envioConfirmacion.parametroBotonUrl());
        assertFalse(envioConfirmacion.directo(), "los avisos salen por la cola, no por sendDirectly");
        assertTrue(envioConfirmacion.externalId().startsWith("notif-"));

        assertEquals("ENVIADA", estadoPorClave(claveConfirmacion));
        assertEquals("fake-msg-1", proveedorMessageIdPorClave(claveConfirmacion));
        assertEquals("wamid-fake-1", wamidPorClave(claveConfirmacion));
        assertEquals(LocalDateTime.of(2026, 12, 21, 15, 10, 0),
                enviadoEnPorClave(claveConfirmacion));
        assertNull(errorPorClave(claveConfirmacion));
        assertEquals(0, intentosPorClave(claveConfirmacion));
        assertEquals(1, contarAuditoria(NotificacionService.ACCION_ENVIADA));
        String datosAudit = datosAuditoria(NotificacionService.ACCION_ENVIADA);
        assertFalse(datosAudit.contains(token), "la auditoría no guarda el gestionToken");
        assertFalse(datosAudit.contains("987654321"), "la auditoría no guarda el teléfono");
        assertEquals("PENDIENTE", estadoPorClave(clave24));
        assertEquals("PENDIENTE", estadoPorClave(clave2));

        // Despachar otra vez no reenvía.
        assertEquals(0, notificacionService.despacharPendientes());
        assertEquals(1, fake.totalEnvios());

        // Recordatorio 24h en su horario (22/12/2026 12:00 Lima = 17:00 UTC).
        reloj.fijar(utc("2026-12-22T12:00"));
        assertEquals(1, notificacionService.despacharPendientes());
        assertEquals(2, fake.totalEnvios());
        EnvioPlantillaWhatsApp envio24 = fake.ultimoEnvio();
        assertEquals("recordatorio_cita_24h", envio24.plantilla());
        assertEquals(parametros, envio24.parametrosCuerpo());
        assertEquals(token, envio24.parametroBotonUrl());
        assertEquals("ENVIADA", estadoPorClave(clave24));
        assertEquals("fake-msg-2", proveedorMessageIdPorClave(clave24));
        assertEquals("wamid-fake-2", wamidPorClave(clave24));
        assertEquals(LocalDateTime.of(2026, 12, 22, 17, 0, 0), enviadoEnPorClave(clave24));
        assertEquals("PENDIENTE", estadoPorClave(clave2));

        // Recordatorio 2h (23/12/2026 10:00 Lima = 15:00 UTC).
        reloj.fijar(utc("2026-12-23T10:00"));
        assertEquals(1, notificacionService.despacharPendientes());
        assertEquals(3, fake.totalEnvios());
        EnvioPlantillaWhatsApp envio2 = fake.ultimoEnvio();
        assertEquals("recordatorio_cita_2h", envio2.plantilla());
        assertEquals(parametros, envio2.parametrosCuerpo());
        assertEquals(token, envio2.parametroBotonUrl());
        assertEquals("ENVIADA", estadoPorClave(clave2));
        assertEquals("fake-msg-3", proveedorMessageIdPorClave(clave2));
        assertEquals(3, contarAuditoria(NotificacionService.ACCION_ENVIADA));
        assertEquals(0, contarAuditoria(NotificacionService.ACCION_NOTIFICACION_FALLIDA));

        // Repetir en el mismo minuto no duplica envíos.
        assertEquals(0, notificacionService.despacharPendientes());
        assertEquals(3, fake.totalEnvios());
    }

    @Test
    void falloDelProveedorReintentaConBackoffDe5Y15MinutosYTerminaFallida() throws Exception {
        long citaId = reservarYConfirmarComoDueno("Bruno C.", "900000031", INICIO_CERCANO);
        String clave = "CONFIRMACION:" + citaId;
        fake.configurarMensajeError("E".repeat(700));
        fake.fallarSiempre(true);

        assertEquals(1, notificacionService.despacharPendientes());
        assertEquals(0, fake.totalEnvios());
        assertEquals(1, fake.totalFallos());
        assertEquals("PENDIENTE", estadoPorClave(clave));
        assertEquals(1, intentosPorClave(clave));
        String error = errorPorClave(clave);
        assertEquals(500, error.length(), "error truncado a 500 caracteres");
        assertEquals(LocalDateTime.of(2026, 12, 21, 15, 15, 0), programadoParaPorClave(clave));
        assertNull(enviadoEnPorClave(clave));
        assertEquals(1, contarAuditoria(NotificacionService.ACCION_NOTIFICACION_FALLIDA));
        assertEquals(0, contarAuditoria(NotificacionService.ACCION_ENVIADA));

        // Antes de 5 minutos no se reintenta.
        assertEquals(0, notificacionService.despacharPendientes());
        reloj.avanzar(Duration.ofMinutes(4).plusSeconds(59));
        assertEquals(0, notificacionService.despacharPendientes());
        assertEquals(1, fake.totalFallos());

        // A los 5 minutos exactos: segundo intento, backoff de 15 minutos.
        reloj.avanzar(Duration.ofSeconds(1));
        assertEquals(1, notificacionService.despacharPendientes());
        assertEquals(2, fake.totalFallos());
        assertEquals("PENDIENTE", estadoPorClave(clave));
        assertEquals(2, intentosPorClave(clave));
        assertEquals(500, errorPorClave(clave).length());
        assertEquals(LocalDateTime.of(2026, 12, 21, 15, 30, 0), programadoParaPorClave(clave));
        assertEquals(2, contarAuditoria(NotificacionService.ACCION_NOTIFICACION_FALLIDA));

        // Antes de 15 minutos no se reintenta; al llegar, tercer fallo → FALLIDA.
        assertEquals(0, notificacionService.despacharPendientes());
        reloj.avanzar(Duration.ofMinutes(15));
        assertEquals(1, notificacionService.despacharPendientes());
        assertEquals(3, fake.totalFallos());
        assertEquals("FALLIDA", estadoPorClave(clave));
        assertEquals(3, intentosPorClave(clave));
        assertEquals(500, errorPorClave(clave).length());
        assertEquals(3, contarAuditoria(NotificacionService.ACCION_NOTIFICACION_FALLIDA));
        String datos = datosAuditoria(NotificacionService.ACCION_NOTIFICACION_FALLIDA).replaceAll("\\s+", "");
        assertTrue(datos.contains("\"estado\":\"FALLIDA\""), "datos: " + datos);
        assertTrue(datos.contains("\"intentos\":3"), "datos: " + datos);

        // Una FALLIDA ya no se reclama aunque pase más tiempo.
        reloj.avanzar(Duration.ofHours(2));
        assertEquals(0, notificacionService.despacharPendientes());
        assertEquals(3, fake.totalFallos());
        assertEquals(0, fake.totalEnvios());
    }

    @Test
    void errorCortoDelProveedorSeGuardaEnLaNotificacionYSeAudita() throws Exception {
        long citaId = reservarYConfirmarComoDueno("Carla D.", "900000032", INICIO_CERCANO);
        String clave = "CONFIRMACION:" + citaId;
        fake.fallarProximo();
        assertEquals(1, notificacionService.despacharPendientes());
        assertEquals("PENDIENTE", estadoPorClave(clave));
        assertEquals(1, intentosPorClave(clave));
        assertTrue(errorPorClave(clave).contains("Fallo simulado del proveedor"));
        String datos = datosAuditoria(NotificacionService.ACCION_NOTIFICACION_FALLIDA);
        assertTrue(datos.contains("Fallo simulado del proveedor"));
        assertFalse(datos.contains("900000032"));
        assertFalse(datos.contains("+51900000032"));

        // El siguiente intento (tras 5 min) ya funciona con el proveedor recuperado.
        reloj.avanzar(Duration.ofMinutes(5));
        assertEquals(1, notificacionService.despacharPendientes());
        assertEquals(1, fake.totalEnvios());
        assertEquals("ENVIADA", estadoPorClave(clave));
        assertNull(errorPorClave(clave));
        assertEquals(1, intentosPorClave(clave));
        assertEquals("fake-msg-1", proveedorMessageIdPorClave(clave));
    }

    @Test
    void optOutPosteriorAlEncoladoCancelaSinEnviar() throws Exception {
        long citaId = reservarYConfirmarComoDueno("Diego M.", "900000033", INICIO_CERCANO);
        String clave = "CONFIRMACION:" + citaId;
        Long clienteId = clienteIdDeCita(citaId);
        Cliente cliente = clienteRepository.findById(clienteId).orElseThrow();
        cliente.marcarOptOutMensajes(Instant.parse("2026-12-21T15:10:00Z"));
        clienteRepository.saveAndFlush(cliente);

        assertEquals(1, notificacionService.despacharPendientes());
        assertEquals(0, fake.totalEnvios());
        assertEquals("CANCELADA", estadoPorClave(clave));
        assertEquals(0, contarAuditoria(NotificacionService.ACCION_ENVIADA));
        assertNull(enviadoEnPorClave(clave));
        assertEquals(0, notificacionService.despacharPendientes());
    }

    @Test
    void citaCanceladaOInicioPasadoAntesDelDespachoSeCancelaSinEnviar() throws Exception {
        // Caso 1: la cita se canceló por fuera del hook (p. ej. cambio directo) y queda PENDIENTE.
        long citaCancelada = reservarYConfirmarComoDueno("Elena O.", "900000034", INICIO_TARDE);
        jdbcTemplate.update("UPDATE cita SET estado = 'CANCELADA' WHERE id = ?", citaCancelada);
        assertEquals(1, notificacionService.despacharPendientes());
        assertEquals(0, fake.totalEnvios());
        assertEquals(1, contarNotificacionesPorEstado(citaCancelada, "PENDIENTE"));
        String claveRecordatorio = "RECORDATORIO_2H:" + citaCancelada + ":"
                + utc(INICIO_TARDE).getEpochSecond();
        assertEquals("PENDIENTE", estadoPorClave(claveRecordatorio));
        reloj.fijar(utc("2026-12-21T14:00"));
        assertEquals(1, notificacionService.despacharPendientes());
        assertEquals(0, fake.totalEnvios());
        assertEquals("CANCELADA", estadoPorClave(claveRecordatorio));

        // Caso 2: la cita sigue CONFIRMADA pero su inicio ya pasó al momento del despacho.
        reloj.fijar(RelojMutableConfig.BASE);
        long citaPasada = reservarYConfirmarComoDueno("Fabián R.", "900000035", INICIO_CERCANO);
        reloj.fijar(utc("2026-12-21T12:00")); // después del inicio 11:30
        assertEquals(1, notificacionService.despacharPendientes());
        assertEquals(0, fake.totalEnvios());
        assertEquals("CANCELADA", estadoPorClave("CONFIRMACION:" + citaPasada));
        assertEquals("CONFIRMADA", jdbcTemplate.queryForObject(
                "SELECT estado FROM cita WHERE id = ?", String.class, citaPasada));
    }

    @Test
    void despachaEnLotesDeHasta20TodasLasPendientesVencidas() throws Exception {
        long citaId = reservarYConfirmarComoDueno("Gabriel T.", "900000036", INICIO_CERCANO);
        for (int i = 1; i <= 20; i++) {
            insertarNotificacionPendienteManual(
                    citaId,
                    "RECORDATORIO_2H",
                    "recordatorio_cita_2h",
                    "MANUAL_BATCH:" + i,
                    Instant.parse("2026-12-21T15:10:00Z"));
        }
        assertEquals(21, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM notificacion WHERE cita_id = ? AND estado = 'PENDIENTE'",
                Integer.class, citaId));
        assertEquals(21, notificacionService.despacharPendientes());
        assertEquals(21, fake.totalEnvios());
        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM notificacion WHERE cita_id = ? AND estado = 'PENDIENTE'",
                Integer.class, citaId));
        assertEquals(21, contarAuditoria(NotificacionService.ACCION_ENVIADA));
    }

    private void prepararEnviandoAtascado(
            String nombre, String telefono, String clave, int intentos, LocalDateTime actualizado)
            throws Exception {
        long citaId = reservarYConfirmarComoDueno(nombre, telefono, INICIO_CERCANO);
        assertEquals(1, notificacionService.despacharPendientes());
        insertarNotificacionPendienteManual(citaId, "RECORDATORIO_2H", "recordatorio_cita_2h",
                clave, Instant.parse("2026-12-21T15:10:00Z"));
        jdbcTemplate.update("""
                UPDATE notificacion SET estado = 'ENVIANDO', intentos = ?, actualizado_en = ?
                WHERE idempotency_key = ?
                """, intentos, actualizado, clave);
    }

    @Test
    void rescataEnviandoAtascadoYLoReintentaEnLaMismaCorrida() throws Exception {
        prepararEnviandoAtascado("Iván L.", "900000041", "LEASE_A", 0,
                LocalDateTime.of(2026, 12, 21, 15, 4, 59));
        assertEquals(1, notificacionService.despacharPendientes());
        assertEquals(2, fake.totalEnvios());
        assertEquals("ENVIADA", estadoPorClave("LEASE_A"));
        assertEquals(1, intentosPorClave("LEASE_A"));
        assertNull(errorPorClave("LEASE_A"));
        assertEquals("fake-msg-2", proveedorMessageIdPorClave("LEASE_A"));
        assertEquals(1, contarAuditoria(NotificacionService.ACCION_NOTIFICACION_FALLIDA));
        String datos = datosAuditoria(NotificacionService.ACCION_NOTIFICACION_FALLIDA).replaceAll("\\s+", "");
        assertTrue(datos.contains("\"error\":\"ENVIO_INTERRUMPIDO\""));
        assertTrue(datos.contains("\"estado\":\"PENDIENTE\""));
    }

    @Test
    void enviandoAtascadoConIntentosAlMaximoPasaAFallidaSinEnviar() throws Exception {
        prepararEnviandoAtascado("Julia M.", "900000042", "LEASE_B", 2,
                LocalDateTime.of(2026, 12, 21, 15, 0, 0));
        assertEquals(0, notificacionService.despacharPendientes());
        assertEquals(1, fake.totalEnvios());
        assertEquals("FALLIDA", estadoPorClave("LEASE_B"));
        assertEquals(3, intentosPorClave("LEASE_B"));
        assertEquals("ENVIO_INTERRUMPIDO", errorPorClave("LEASE_B"));
        assertEquals(1, contarAuditoria(NotificacionService.ACCION_NOTIFICACION_FALLIDA));
        assertTrue(datosAuditoria(NotificacionService.ACCION_NOTIFICACION_FALLIDA)
                .replaceAll("\\s+", "").contains("\"estado\":\"FALLIDA\""));
    }
}
