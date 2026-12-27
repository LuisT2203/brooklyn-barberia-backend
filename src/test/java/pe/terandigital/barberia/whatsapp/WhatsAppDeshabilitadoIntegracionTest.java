package pe.terandigital.barberia.whatsapp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte.SesionPrueba;
import pe.terandigital.barberia.soporte.RelojMutableConfig;

/**
 * Interruptor maestro apagado (y sin credenciales): el arranque no falla, no se envía OTP, la
 * reserva responde requiereVerificacionTelefono=false y la confirmación sigue funcionando igual
 * que antes. Los endpoints nuevos de verificación/reenvío quedan inertes con 409 claro.
 */
@SpringBootTest(properties = {
        "app.whatsapp.habilitado=false",
        "app.whatsapp.api-key=",
        "app.whatsapp.from-phone=",
        "app.whatsapp.otp-pepper="
})
@AutoConfigureMockMvc
@Import(RelojMutableConfig.class)
class WhatsAppDeshabilitadoIntegracionTest extends WhatsAppBaseIntegracionTest {

    @Test
    void maestroApagadoNoEnviaOtpNoBloqueaYLosEndpointsNuevosQuedanInertes() throws Exception {
        MvcResult reserva = reservarSimple("987654321");
        assertEquals(201, reserva.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(reserva));
        assertEquals(false, ApiPruebaSoporte.jsonCrudo(reserva, "$.requiereVerificacionTelefono"));
        String token = ApiPruebaSoporte.json(reserva, "$.gestionToken");
        Long citaId = idUltimaCita();
        Long clienteId = clienteIdDeCita(citaId);

        assertEquals(0, fake.totalEnvios());
        assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM codigo_whatsapp", Integer.class));

        mockMvc.perform(get("/api/publico/citas/" + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("PENDIENTE"))
                .andExpect(jsonPath("$.telefonoVerificado").value(false))
                .andExpect(jsonPath("$.requiereVerificacionTelefono").value(false));

        esperarError(verificar(token, "123456"), 409, "VERIFICACION_NO_HABILITADA",
                MENSAJE_VERIFICACION_NO_HABILITADA);
        esperarError(reenviar(token), 409, "VERIFICACION_NO_HABILITADA",
                MENSAJE_VERIFICACION_NO_HABILITADA);
        assertEquals(0, fake.totalEnvios());
        assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM codigo_whatsapp", Integer.class));

        // La confirmación del dueño y del barbero funciona normal sin verificación.
        SesionPrueba sesionDueno = sesionDuenoBrooklyn();
        SesionPrueba sesionLeo = sesionLeoBarbero();
        mockMvc.perform(get("/api/admin/agenda").session(sesionDueno.sesion()).param("fecha", "2026-12-21"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.citas[0].telefonoVerificado").value(false));
        MvcResult confirmada = confirmarDueno(citaId, sesionDueno);
        assertEquals(200, confirmada.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(confirmada));
        assertEquals("CONFIRMADA", ApiPruebaSoporte.json(confirmada, "$.estado"));
        assertEquals(false, ApiPruebaSoporte.jsonCrudo(confirmada, "$.telefonoVerificado"));
        assertEquals("CONFIRMADA", estadoCitaBd(citaId));
        assertNull(jdbcTemplate.queryForObject(
                "SELECT telefono_verificado_en FROM cliente WHERE id = ?", LocalDateTime.class, clienteId));

        MvcResult segunda = reservarValida(
                corte.getId(), leo.getId(), "2026-12-21T17:00", "Bruno C.", "900000031");
        assertEquals(201, segunda.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(segunda));
        String token2 = ApiPruebaSoporte.json(segunda, "$.gestionToken");
        assertEquals(false, ApiPruebaSoporte.jsonCrudo(segunda, "$.requiereVerificacionTelefono"));
        Long cita2Id = idUltimaCita();
        MvcResult confirmadaBarbero = confirmarBarbero(cita2Id, sesionLeo);
        assertEquals(200, confirmadaBarbero.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(confirmadaBarbero));
        assertEquals("CONFIRMADA", ApiPruebaSoporte.json(confirmadaBarbero, "$.estado"));
        assertEquals(0, fake.totalEnvios());
        assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM codigo_whatsapp", Integer.class));
        mockMvc.perform(get("/api/publico/citas/" + token2))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("CONFIRMADA"))
                .andExpect(jsonPath("$.requiereVerificacionTelefono").value(false));
    }
}
