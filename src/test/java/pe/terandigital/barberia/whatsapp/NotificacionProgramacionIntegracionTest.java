package pe.terandigital.barberia.whatsapp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.model.EstadoCita;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte.SesionPrueba;
import pe.terandigital.barberia.soporte.RelojMutableConfig;
import pe.terandigital.barberia.service.NotificacionService;

/**
 * Programación del outbox al confirmar citas públicas: CONFIRMACION inmediata, recordatorios
 * 24 h/2 h solo si son futuros, parámetros congelados en orden, idempotencia, citas manuales,
 * opt-out y confirmación por dueño/barbero.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(RelojMutableConfig.class)
class NotificacionProgramacionIntegracionTest extends NotificacionBaseIntegracionTest {

    private static final String INICIO_LEJANO = "2026-12-23T12:00";
    private static final String INICIO_MEDIO = "2026-12-21T20:00";
    private static final String INICIO_CERCANO = "2026-12-21T11:30";

    @Test
    void confirmarPublicaComoDuenoConInicioLejanoCreaConfirmacionYAmbosRecordatorios() throws Exception {
        long citaId = reservarYConfirmarComoDueno("Ana Pérez", "987654321", INICIO_LEJANO);
        long segundosInicio = utc(INICIO_LEJANO).getEpochSecond();
        String claveConfirmacion = "CONFIRMACION:" + citaId;
        String clave24 = "RECORDATORIO_24H:" + citaId + ":" + segundosInicio;
        String clave2 = "RECORDATORIO_2H:" + citaId + ":" + segundosInicio;

        assertEquals(3, contarNotificaciones(citaId));
        assertEquals(List.of("CONFIRMACION", "RECORDATORIO_24H", "RECORDATORIO_2H"),
                tiposNotificaciones(citaId));

        assertEquals("confirmacion_cita", plantillaPorClave(claveConfirmacion));
        assertEquals("recordatorio_cita_24h", plantillaPorClave(clave24));
        assertEquals("recordatorio_cita_2h", plantillaPorClave(clave2));
        assertEquals("PENDIENTE", estadoPorClave(claveConfirmacion));
        assertEquals("PENDIENTE", estadoPorClave(clave24));
        assertEquals("PENDIENTE", estadoPorClave(clave2));

        // Confirmación = ahora (10:10 Lima = 15:10 UTC); 24h = 12:00 Lima del día anterior
        // (17:00 UTC); 2h = 10:00 Lima del mismo día (15:00 UTC).
        assertEquals(LocalDateTime.of(2026, 12, 21, 15, 10, 0),
                programadoParaPorClave(claveConfirmacion));
        assertEquals(LocalDateTime.of(2026, 12, 22, 17, 0, 0),
                programadoParaPorClave(clave24));
        assertEquals(LocalDateTime.of(2026, 12, 23, 15, 0, 0),
                programadoParaPorClave(clave2));

        String token = jdbcTemplate.queryForObject(
                "SELECT gestion_token FROM cita WHERE id = ?", String.class, citaId);
        List<String> parametrosEsperados = List.of(
                "Ana Pérez", "Brooklyn Barbería 2.0", "Corte clásico", "23/12/2026 12:00", "Leo");
        for (String clave : List.of(claveConfirmacion, clave24, clave2)) {
            DatosNotif datos = leerDatosNotif(datosJsonPorClave(clave));
            assertEquals(parametrosEsperados, datos.parametrosCuerpo());
            assertEquals(token, datos.parametroBotonUrl());
            String datosJson = datosJsonPorClave(clave);
            assertTrue(datosJson.startsWith("{\"parametrosCuerpo\":["),
                    "datos_json debe guardar parametrosCuerpo congelados: " + datosJson);
            assertTrue(datosJson.contains("\"parametroBotonUrl\":\"" + token + "\""));
            assertEquals(0, intentosPorClave(clave));
            assertNull(enviadoEnPorClave(clave));
            assertNull(proveedorMessageIdPorClave(clave));
            assertNull(errorPorClave(clave));
        }
        assertEquals("+51987654321", jdbcTemplate.queryForObject(
                "SELECT telefono_e164 FROM notificacion WHERE idempotency_key = ?",
                String.class, claveConfirmacion));
        assertEquals("es_PE", jdbcTemplate.queryForObject(
                "SELECT idioma FROM notificacion WHERE idempotency_key = ?",
                String.class, claveConfirmacion));
        assertEquals("FAKE", jdbcTemplate.queryForObject(
                "SELECT proveedor FROM notificacion WHERE idempotency_key = ?",
                String.class, claveConfirmacion));

        // Auditoría sin token ni teléfono.
        assertEquals(3, contarAuditoria(NotificacionService.ACCION_NOTIFICACION_CREADA));
        List<String> datosAuditoria = jdbcTemplate.queryForList(
                "SELECT datos_json FROM auditoria WHERE accion = ?",
                String.class, NotificacionService.ACCION_NOTIFICACION_CREADA);
        for (String datos : datosAuditoria) {
            assertFalse(datos.contains(token), "la auditoría no debe guardar el gestionToken");
            assertFalse(datos.contains("987654321"), "la auditoría no debe guardar el teléfono");
        }
        assertEquals(3, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auditoria WHERE accion = ? AND entidad = 'notificacion' AND usuario_id IS NULL",
                Integer.class, NotificacionService.ACCION_NOTIFICACION_CREADA));
    }

    @Test
    void confirmarPublicaAMenosDe24hCreaConfirmacionYRecordatorio2h() throws Exception {
        long citaId = reservarYConfirmarComoDueno("Bruno C.", "900000001", INICIO_MEDIO);
        long segundosInicio = utc(INICIO_MEDIO).getEpochSecond();
        assertEquals(2, contarNotificaciones(citaId));
        assertEquals(List.of("CONFIRMACION", "RECORDATORIO_2H"), tiposNotificaciones(citaId));
        assertEquals("PENDIENTE", estadoPorClave("CONFIRMACION:" + citaId));
        assertEquals("PENDIENTE", estadoPorClave("RECORDATORIO_2H:" + citaId + ":" + segundosInicio));
        assertEquals(LocalDateTime.of(2026, 12, 21, 15, 10, 0),
                programadoParaPorClave("CONFIRMACION:" + citaId));
        // 20:00 Lima = 01:00 UTC del 22/12; 2 h antes = 18:00 Lima = 23:00 UTC del 21/12.
        assertEquals(LocalDateTime.of(2026, 12, 21, 23, 0, 0),
                programadoParaPorClave("RECORDATORIO_2H:" + citaId + ":" + segundosInicio));
        assertEquals("20:00", leerDatosNotif(datosJsonPorClave(
                "CONFIRMACION:" + citaId)).parametrosCuerpo().get(3).substring(11));
    }

    @Test
    void confirmarPublicaAMenosDe2hSoloCreaConfirmacion() throws Exception {
        long citaId = reservarYConfirmarComoDueno("Carla D.", "900000002", INICIO_CERCANO);
        assertEquals(1, contarNotificaciones(citaId));
        assertEquals(List.of("CONFIRMACION"), tiposNotificaciones(citaId));
        assertEquals("PENDIENTE", estadoPorClave("CONFIRMACION:" + citaId));
        assertEquals(LocalDateTime.of(2026, 12, 21, 15, 10, 0),
                programadoParaPorClave("CONFIRMACION:" + citaId));
        assertEquals(List.of("Carla D.", "Brooklyn Barbería 2.0", "Corte clásico", "21/12/2026 11:30", "Leo"),
                leerDatosNotif(datosJsonPorClave("CONFIRMACION:" + citaId)).parametrosCuerpo());
    }

    @Test
    void confirmarPublicaComoBarberoTambienGeneraNotificaciones() throws Exception {
        long citaId = reservarYConfirmarComoBarbero("Diego M.", "900000003", INICIO_CERCANO);
        assertEquals(1, contarNotificaciones(citaId));
        assertEquals(List.of("CONFIRMACION"), tiposNotificaciones(citaId));
        assertEquals("PENDIENTE", estadoPorClave("CONFIRMACION:" + citaId));
        assertEquals(1, contarAuditoria(NotificacionService.ACCION_NOTIFICACION_CREADA));
    }

    @Test
    void clienteEnOptOutNoGeneraNotificacionesAlConfirmar() throws Exception {
        Cliente cliente = crearClienteVerificado("Elena O.", "900000004");
        cliente.marcarOptOutMensajes(Instant.parse("2026-12-20T15:00:00Z"));
        clienteRepository.saveAndFlush(cliente);

        MvcResult reserva = reservarValida(
                corte.getId(), leo.getId(), INICIO_CERCANO, "Elena O.", "900000004");
        assertEquals(201, reserva.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(reserva));
        long citaId = idUltimaCita();
        MvcResult confirmada = confirmarDueno(citaId, sesionDuenoBrooklyn());
        assertEquals(200, confirmada.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(confirmada));

        assertEquals(0, contarNotificaciones(citaId));
        assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM notificacion", Integer.class));
        assertEquals(0, contarAuditoria(NotificacionService.ACCION_NOTIFICACION_CREADA));
    }

    @Test
    void citaManualNoGeneraNotificacionesNiAlConfirmarNiAlReprogramar() throws Exception {
        Cliente clienteManual = guardarCliente(negocio, "Manual Sin Verificar", "900000010");
        Cita manualPendiente = guardarCita(
                negocio, clienteManual, leo, corte, local("2026-12-21T16:00"), EstadoCita.PENDIENTE);
        SesionPrueba dueno = sesionDuenoBrooklyn();
        MvcResult confirmada = confirmarDueno(manualPendiente.getId(), dueno);
        assertEquals(200, confirmada.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(confirmada));
        assertEquals(0, contarNotificaciones(manualPendiente.getId()));

        Cita manualConfirmada = guardarCita(
                negocio, clienteManual, dani, corte, local("2026-12-21T17:00"), EstadoCita.CONFIRMADA);
        MvcResult reprogramada = ApiPruebaSoporte.postConSesion(
                mockMvc,
                "/api/admin/citas/" + manualConfirmada.getId() + "/reprogramar",
                "{\"inicio\":\"2026-12-22T17:00\"}",
                dueno);
        assertEquals(200, reprogramada.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(reprogramada));
        assertEquals(0, contarNotificaciones(manualConfirmada.getId()));
        assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM notificacion", Integer.class));
        assertEquals(0, contarAuditoria(NotificacionService.ACCION_NOTIFICACION_CREADA));
    }
}
