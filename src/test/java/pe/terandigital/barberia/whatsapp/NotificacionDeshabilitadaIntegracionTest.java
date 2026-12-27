package pe.terandigital.barberia.whatsapp;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte.SesionPrueba;
import pe.terandigital.barberia.soporte.RelojMutableConfig;
import pe.terandigital.barberia.service.NotificacionService;

/**
 * Con el interruptor maestro apagado no se encolan notificaciones al confirmar, reprogramar
 * sigue cancelando pendientes existentes y el despacho cancela sin llamar al proveedor.
 */
@SpringBootTest(properties = {
        "app.whatsapp.habilitado=false",
        "app.whatsapp.api-key=",
        "app.whatsapp.from-phone=",
        "app.whatsapp.otp-pepper="
})
@AutoConfigureMockMvc
@Import(RelojMutableConfig.class)
class NotificacionDeshabilitadaIntegracionTest extends NotificacionBaseIntegracionTest {

    @Test
    void deshabilitadoNoEncolaNadaYDespachoOHooksCancelanPendientesSinEnviar() throws Exception {
        MvcResult reserva = reservarConClienteVerificado(
                "Ana Pérez", "987654321", "2026-12-21T16:00");
        assertEquals(201, reserva.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(reserva));
        long citaId = idUltimaCita();
        MvcResult confirmada = confirmarDueno(citaId, sesionDuenoBrooklyn());
        assertEquals(200, confirmada.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(confirmada));
        assertEquals(0, contarNotificaciones(citaId));
        assertEquals(0, fake.totalEnvios());
        assertEquals(0, contarAuditoria(NotificacionService.ACCION_NOTIFICACION_CREADA));

        // Reprogramar con maestro apagado igual cancela pendientes existentes y no crea nuevas.
        insertarNotificacionPendienteManual(
                citaId, "RECORDATORIO_2H", "recordatorio_cita_2h",
                "MANUAL_REPROGRAMAR:" + citaId, utc("2026-12-21T14:00"));
        SesionPrueba dueno = sesionDuenoBrooklyn();
        MvcResult reprogramada = ApiPruebaSoporte.postConSesion(
                mockMvc,
                "/api/admin/citas/" + citaId + "/reprogramar",
                "{\"inicio\":\"2026-12-21T17:00\"}",
                dueno);
        assertEquals(200, reprogramada.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(reprogramada));
        assertEquals("CANCELADA", estadoPorClave("MANUAL_REPROGRAMAR:" + citaId));
        assertEquals(1, contarNotificaciones(citaId));
        assertEquals(0, fake.totalEnvios());
        assertEquals(0, contarAuditoria(NotificacionService.ACCION_NOTIFICACION_CREADA));

        // Una notificación PENDIENTE vencida se cancela en el despacho sin llamar al proveedor.
        insertarNotificacionPendienteManual(
                citaId, "RECORDATORIO_2H", "recordatorio_cita_2h",
                "MANUAL_DESPACHO:" + citaId, utc("2026-12-21T10:00"));
        assertEquals("PENDIENTE", estadoPorClave("MANUAL_DESPACHO:" + citaId));
        assertEquals(1, notificacionService.despacharPendientes());
        assertEquals("CANCELADA", estadoPorClave("MANUAL_DESPACHO:" + citaId));
        assertEquals(0, fake.totalEnvios());
        assertEquals(0, contarAuditoria(NotificacionService.ACCION_ENVIADA));
    }
}
