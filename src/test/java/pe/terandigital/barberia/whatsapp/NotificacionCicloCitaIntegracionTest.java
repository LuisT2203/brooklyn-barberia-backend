package pe.terandigital.barberia.whatsapp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.model.EstadoCita;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte.SesionPrueba;
import pe.terandigital.barberia.soporte.RelojMutableConfig;
import pe.terandigital.barberia.service.NotificacionService;

/**
 * Hooks de ciclo de vida de la cita sobre el outbox: reprogramar (dueño y público) cancela
 * pendientes y reprograma recordatorios sin duplicar; cancelar, no-show, atender/finalizar y
 * expirar cancelan pendientes; el despacho posterior no envía nada cancelado.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(RelojMutableConfig.class)
class NotificacionCicloCitaIntegracionTest extends NotificacionBaseIntegracionTest {

    private static final String INICIO_LEJANO = "2026-12-23T12:00";
    private static final String INICIO_CERCANO = "2026-12-21T16:00";

    private MvcResult reprogramarAdmin(Long citaId, String inicio, SesionPrueba sesion) throws Exception {
        return ApiPruebaSoporte.postConSesion(
                mockMvc,
                "/api/admin/citas/" + citaId + "/reprogramar",
                "{\"inicio\":" + esc(inicio) + "}",
                sesion);
    }

    private MvcResult reprogramarPublico(String token, String inicio) throws Exception {
        return mockMvc.perform(post("/api/publico/citas/" + token + "/reprogramar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"inicio\":" + esc(inicio) + "}"))
                .andReturn();
    }

    private MvcResult cancelarPublico(String token) throws Exception {
        return mockMvc.perform(post("/api/publico/citas/" + token + "/cancelar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andReturn();
    }

    @Test
    void reprogramarConfirmadaCancelaPendientesYCreaRecordatoriosConNuevoInicio() throws Exception {
        long citaId = reservarYConfirmarComoDueno("Ana Pérez", "987654321", INICIO_LEJANO);
        long inicioViejo = utc(INICIO_LEJANO).getEpochSecond();
        assertEquals(1, notificacionService.despacharPendientes());
        assertEquals(1, fake.totalEnvios());
        assertEquals("ENVIADA", estadoPorClave("CONFIRMACION:" + citaId));
        assertEquals("PENDIENTE", estadoPorClave("RECORDATORIO_24H:" + citaId + ":" + inicioViejo));
        assertEquals("PENDIENTE", estadoPorClave("RECORDATORIO_2H:" + citaId + ":" + inicioViejo));

        String inicioNuevo = "2026-12-24T12:00";
        long inicioNuevoEpoch = utc(inicioNuevo).getEpochSecond();
        SesionPrueba dueno = sesionDuenoBrooklyn();
        MvcResult reprogramada = reprogramarAdmin(citaId, inicioNuevo, dueno);
        assertEquals(200, reprogramada.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(reprogramada));
        assertEquals("CONFIRMADA", ApiPruebaSoporte.json(reprogramada, "$.estado"));

        // Las viejas recordatorios quedan canceladas; la confirmación ya enviada no cambia.
        assertEquals("ENVIADA", estadoPorClave("CONFIRMACION:" + citaId));
        assertEquals("CANCELADA", estadoPorClave("RECORDATORIO_24H:" + citaId + ":" + inicioViejo));
        assertEquals("CANCELADA", estadoPorClave("RECORDATORIO_2H:" + citaId + ":" + inicioViejo));
        // Las nuevas se programan para el nuevo inicio y con los datos congelados nuevos.
        String nueva24 = "RECORDATORIO_24H:" + citaId + ":" + inicioNuevoEpoch;
        String nueva2 = "RECORDATORIO_2H:" + citaId + ":" + inicioNuevoEpoch;
        assertEquals("PENDIENTE", estadoPorClave(nueva24));
        assertEquals("PENDIENTE", estadoPorClave(nueva2));
        assertEquals(LocalDateTime.of(2026, 12, 23, 17, 0, 0), programadoParaPorClave(nueva24));
        assertEquals(LocalDateTime.of(2026, 12, 24, 15, 0, 0), programadoParaPorClave(nueva2));
        assertEquals("24/12/2026 12:00",
                leerDatosNotif(datosJsonPorClave(nueva24)).parametrosCuerpo().get(3));
        assertEquals("24/12/2026 12:00",
                leerDatosNotif(datosJsonPorClave(nueva2)).parametrosCuerpo().get(3));
        assertEquals(5, contarNotificaciones(citaId));
        assertEquals(2, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM notificacion WHERE cita_id = ? AND estado = 'PENDIENTE'",
                Integer.class, citaId));
        assertEquals(5, contarAuditoria(NotificacionService.ACCION_NOTIFICACION_CREADA));

        // En el horario viejo ya no se envía nada; en el nuevo sí sale el recordatorio 24h.
        reloj.fijar(utc("2026-12-22T12:00"));
        assertEquals(0, notificacionService.despacharPendientes());
        assertEquals(1, fake.totalEnvios());
        reloj.fijar(utc("2026-12-23T12:00"));
        assertEquals(1, notificacionService.despacharPendientes());
        assertEquals(2, fake.totalEnvios());
        assertEquals("ENVIADA", estadoPorClave(nueva24));
        assertEquals("PENDIENTE", estadoPorClave(nueva2));
    }

    @Test
    void reprogramarALaMismaHoraNoDuplicaNotificaciones() throws Exception {
        long citaId = reservarYConfirmarComoDueno("Bruno C.", "900000020", INICIO_LEJANO);
        long inicioEpoch = utc(INICIO_LEJANO).getEpochSecond();
        assertEquals(1, notificacionService.despacharPendientes());
        assertEquals("ENVIADA", estadoPorClave("CONFIRMACION:" + citaId));
        assertEquals(3, contarNotificaciones(citaId));

        SesionPrueba dueno = sesionDuenoBrooklyn();
        MvcResult reprogramada = reprogramarAdmin(citaId, INICIO_LEJANO, dueno);
        assertEquals(200, reprogramada.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(reprogramada));

        assertEquals(3, contarNotificaciones(citaId), "no debe duplicar filas al reprogramar a la misma hora");
        assertEquals("ENVIADA", estadoPorClave("CONFIRMACION:" + citaId));
        assertEquals("PENDIENTE", estadoPorClave("RECORDATORIO_24H:" + citaId + ":" + inicioEpoch));
        assertEquals("PENDIENTE", estadoPorClave("RECORDATORIO_2H:" + citaId + ":" + inicioEpoch));
        assertEquals(2, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM notificacion WHERE cita_id = ? AND estado = 'PENDIENTE'",
                Integer.class, citaId));
        assertEquals(LocalDateTime.of(2026, 12, 22, 17, 0, 0),
                programadoParaPorClave("RECORDATORIO_24H:" + citaId + ":" + inicioEpoch));
        assertEquals(LocalDateTime.of(2026, 12, 23, 15, 0, 0),
                programadoParaPorClave("RECORDATORIO_2H:" + citaId + ":" + inicioEpoch));
    }

    @Test
    void reprogramarPublicaConfirmadaActualizaRecordatorios() throws Exception {
        MvcResult reserva = reservarConClienteVerificado("Carla D.", "900000021", INICIO_LEJANO);
        assertEquals(201, reserva.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(reserva));
        String token = ApiPruebaSoporte.json(reserva, "$.gestionToken");
        long citaId = idUltimaCita();
        MvcResult confirmada = confirmarDueno(citaId, sesionDuenoBrooklyn());
        assertEquals(200, confirmada.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(confirmada));
        assertEquals(1, notificacionService.despacharPendientes());
        assertEquals(1, fake.totalEnvios());

        long inicioViejo = utc(INICIO_LEJANO).getEpochSecond();
        String inicioNuevo = "2026-12-23T15:00";
        long inicioNuevoEpoch = utc(inicioNuevo).getEpochSecond();
        MvcResult reprogramada = reprogramarPublico(token, inicioNuevo);
        assertEquals(200, reprogramada.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(reprogramada));

        assertEquals("ENVIADA", estadoPorClave("CONFIRMACION:" + citaId));
        assertEquals("CANCELADA", estadoPorClave("RECORDATORIO_24H:" + citaId + ":" + inicioViejo));
        assertEquals("CANCELADA", estadoPorClave("RECORDATORIO_2H:" + citaId + ":" + inicioViejo));
        String nueva24 = "RECORDATORIO_24H:" + citaId + ":" + inicioNuevoEpoch;
        String nueva2 = "RECORDATORIO_2H:" + citaId + ":" + inicioNuevoEpoch;
        assertEquals("PENDIENTE", estadoPorClave(nueva24));
        assertEquals("PENDIENTE", estadoPorClave(nueva2));
        assertEquals(LocalDateTime.of(2026, 12, 22, 20, 0, 0), programadoParaPorClave(nueva24));
        assertEquals(LocalDateTime.of(2026, 12, 23, 18, 0, 0), programadoParaPorClave(nueva2));
        assertEquals("23/12/2026 15:00",
                leerDatosNotif(datosJsonPorClave(nueva2)).parametrosCuerpo().get(3));
        assertEquals(5, contarNotificaciones(citaId));
    }

    @Test
    void reprogramarPendienteCancelaNotificacionesPendientesSinCrearNuevas() throws Exception {
        MvcResult reserva = reservarConClienteVerificado("Diego M.", "900000022", INICIO_CERCANO);
        assertEquals(201, reserva.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(reserva));
        String token = ApiPruebaSoporte.json(reserva, "$.gestionToken");
        long citaId = idUltimaCita();
        long notifId = insertarNotificacionPendienteManual(
                citaId, "RECORDATORIO_2H", "recordatorio_cita_2h",
                "RECORDATORIO_2H:manual:" + citaId, utc("2026-12-21T14:00"));
        assertEquals("PENDIENTE", estadoPorClave("RECORDATORIO_2H:manual:" + citaId));

        MvcResult reprogramada = reprogramarPublico(token, "2026-12-21T17:00");
        assertEquals(200, reprogramada.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(reprogramada));
        assertEquals("CANCELADA", estadoPorClave("RECORDATORIO_2H:manual:" + citaId));
        assertEquals(1, contarNotificaciones(citaId));
        assertEquals("PENDIENTE", ApiPruebaSoporte.json(reprogramada, "$.estado"));
        assertEquals(notifId, jdbcTemplate.queryForObject(
                "SELECT id FROM notificacion WHERE idempotency_key = ?",
                Long.class, "RECORDATORIO_2H:manual:" + citaId));
    }

    @Test
    void cancelarAdminCancelaPendientesYDespachoNoEnvia() throws Exception {
        long citaId = reservarYConfirmarComoDueno("Elena O.", "900000023", INICIO_CERCANO);
        assertEquals(2, contarNotificaciones(citaId));
        assertEquals(1, notificacionService.despacharPendientes());
        assertEquals(1, fake.totalEnvios());
        assertEquals("PENDIENTE", estadoPorClave("RECORDATORIO_2H:" + citaId + ":"
                + utc(INICIO_CERCANO).getEpochSecond()));

        SesionPrueba dueno = sesionDuenoBrooklyn();
        MvcResult cancelada = ApiPruebaSoporte.postConSesion(
                mockMvc, "/api/admin/citas/" + citaId + "/cancelar", "{}", dueno);
        assertEquals(200, cancelada.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(cancelada));
        assertEquals("CANCELADA", ApiPruebaSoporte.json(cancelada, "$.estado"));
        assertEquals(0, contarNotificacionesPorEstado(citaId, "PENDIENTE"));
        assertEquals("CANCELADA", estadoPorClave(
                "RECORDATORIO_2H:" + citaId + ":" + utc(INICIO_CERCANO).getEpochSecond()));

        reloj.fijar(utc("2026-12-21T14:00"));
        assertEquals(0, notificacionService.despacharPendientes());
        assertEquals(1, fake.totalEnvios());
    }

    @Test
    void cancelarPublicaCancelaPendientesYDespachoNoEnvia() throws Exception {
        MvcResult reserva = reservarConClienteVerificado("Iván P.", "900000027", INICIO_CERCANO);
        assertEquals(201, reserva.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(reserva));
        String token = ApiPruebaSoporte.json(reserva, "$.gestionToken");
        long citaId = idUltimaCita();
        MvcResult confirmada = confirmarDueno(citaId, sesionDuenoBrooklyn());
        assertEquals(200, confirmada.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(confirmada));
        assertEquals(1, notificacionService.despacharPendientes());
        assertEquals(1, fake.totalEnvios());
        String claveRecordatorio = "RECORDATORIO_2H:" + citaId + ":"
                + utc(INICIO_CERCANO).getEpochSecond();
        assertEquals("PENDIENTE", estadoPorClave(claveRecordatorio));

        MvcResult cancelada = cancelarPublico(token);
        assertEquals(200, cancelada.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(cancelada));
        assertEquals("CANCELADA", ApiPruebaSoporte.json(cancelada, "$.estado"));
        assertEquals(0, contarNotificacionesPorEstado(citaId, "PENDIENTE"));
        assertEquals("CANCELADA", estadoPorClave(claveRecordatorio));

        reloj.fijar(utc("2026-12-21T14:00"));
        assertEquals(0, notificacionService.despacharPendientes());
        assertEquals(1, fake.totalEnvios());
    }

    @Test
    void noShowCancelaPendientesYDespachoNoEnvia() throws Exception {
        long citaId = reservarYConfirmarComoDueno("Fabián R.", "900000024", INICIO_CERCANO);
        assertEquals(1, notificacionService.despacharPendientes());
        assertEquals(1, fake.totalEnvios());
        assertEquals("PENDIENTE", estadoPorClave("RECORDATORIO_2H:" + citaId + ":"
                + utc(INICIO_CERCANO).getEpochSecond()));

        SesionPrueba dueno = sesionDuenoBrooklyn();
        MvcResult noShow = ApiPruebaSoporte.postConSesion(
                mockMvc, "/api/admin/citas/" + citaId + "/no-asistio", "{}", dueno);
        assertEquals(200, noShow.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(noShow));
        assertEquals("NO_ASISTIO", ApiPruebaSoporte.json(noShow, "$.estado"));
        assertEquals(0, contarNotificacionesPorEstado(citaId, "PENDIENTE"));
        assertEquals("CANCELADA", estadoPorClave(
                "RECORDATORIO_2H:" + citaId + ":" + utc(INICIO_CERCANO).getEpochSecond()));

        reloj.fijar(utc("2026-12-21T14:00"));
        assertEquals(0, notificacionService.despacharPendientes());
        assertEquals(1, fake.totalEnvios());
    }

    @Test
    void atenderYFinalizarCancelanPendientesYDespachoNoEnvia() throws Exception {
        long citaId = reservarYConfirmarComoDueno("Gabriel T.", "900000025", INICIO_CERCANO);
        assertEquals(1, notificacionService.despacharPendientes());
        assertEquals(1, fake.totalEnvios());
        String claveRecordatorio = "RECORDATORIO_2H:" + citaId + ":" + utc(INICIO_CERCANO).getEpochSecond();
        assertEquals("PENDIENTE", estadoPorClave(claveRecordatorio));

        SesionPrueba dueno = sesionDuenoBrooklyn();
        MvcResult atendida = ApiPruebaSoporte.postConSesion(
                mockMvc, "/api/admin/citas/" + citaId + "/atender", "{}", dueno);
        assertEquals(200, atendida.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(atendida));
        assertEquals("EN_ATENCION", ApiPruebaSoporte.json(atendida, "$.estado"));
        assertEquals(0, contarNotificacionesPorEstado(citaId, "PENDIENTE"));
        assertEquals("CANCELADA", estadoPorClave(claveRecordatorio));

        MvcResult finalizada = ApiPruebaSoporte.postConSesion(
                mockMvc, "/api/admin/citas/" + citaId + "/finalizar", "{}", dueno);
        assertEquals(200, finalizada.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(finalizada));
        assertEquals("COMPLETADA", ApiPruebaSoporte.json(finalizada, "$.estado"));
        assertEquals(0, contarNotificacionesPorEstado(citaId, "PENDIENTE"));

        reloj.fijar(utc("2026-12-21T14:00"));
        assertEquals(0, notificacionService.despacharPendientes());
        assertEquals(1, fake.totalEnvios());
    }

    @Test
    void expirarReservaCancelaPendientesYDespachoNoEnvia() throws Exception {
        Cliente cliente = crearClienteVerificado("Hugo V.", "900000026");
        MvcResult reserva = reservarValida(
                corte.getId(), leo.getId(), INICIO_CERCANO, "Hugo V.", "900000026");
        assertEquals(201, reserva.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(reserva));
        long citaId = idUltimaCita();
        assertEquals(cliente.getId(), jdbcTemplate.queryForObject(
                "SELECT cliente_id FROM cita WHERE id = ?", Long.class, citaId));
        insertarNotificacionPendienteManual(
                citaId, "RECORDATORIO_2H", "recordatorio_cita_2h",
                "RECORDATORIO_2H:expiracion:" + citaId, utc("2026-12-21T14:00"));
        assertEquals("PENDIENTE", estadoPorClave("RECORDATORIO_2H:expiracion:" + citaId));

        reloj.avanzar(Duration.ofMinutes(15)); // 10:25 Lima = 15:25 UTC, retención vencida
        assertEquals(1, expiracionCitasService.expirarVencidas());
        assertEquals("EXPIRADA", jdbcTemplate.queryForObject(
                "SELECT estado FROM cita WHERE id = ?", String.class, citaId));
        assertEquals("CANCELADA", estadoPorClave("RECORDATORIO_2H:expiracion:" + citaId));
        assertEquals(0, contarNotificacionesPorEstado(citaId, "PENDIENTE"));
        assertEquals(0, notificacionService.despacharPendientes());
        assertEquals(0, fake.totalEnvios());
        assertNull(jdbcTemplate.queryForObject(
                "SELECT enviado_en FROM notificacion WHERE idempotency_key = ?",
                LocalDateTime.class, "RECORDATORIO_2H:expiracion:" + citaId));
    }
}
