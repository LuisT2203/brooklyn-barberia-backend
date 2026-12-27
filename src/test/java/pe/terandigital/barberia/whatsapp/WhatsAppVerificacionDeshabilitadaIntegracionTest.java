package pe.terandigital.barberia.whatsapp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte.SesionPrueba;
import pe.terandigital.barberia.soporte.RelojMutableConfig;

/**
 * Sub-interruptor de verificación apagado con el maestro encendido: no se emiten OTP, la
 * reserva no exige verificación, la confirmación no se bloquea y los endpoints nuevos quedan
 * inertes.
 */
@SpringBootTest(properties = "app.whatsapp.verificacion-habilitada=false")
@AutoConfigureMockMvc
@Import(RelojMutableConfig.class)
class WhatsAppVerificacionDeshabilitadaIntegracionTest extends WhatsAppBaseIntegracionTest {

    @Test
    void verificacionApagadaConMaestroEncendidoNoPideOtpNiBloqueaConfirmacion() throws Exception {
        MvcResult reserva = reservarSimple("987654321");
        assertEquals(201, reserva.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(reserva));
        assertEquals(false, ApiPruebaSoporte.jsonCrudo(reserva, "$.requiereVerificacionTelefono"));
        String token = ApiPruebaSoporte.json(reserva, "$.gestionToken");
        Long citaId = idUltimaCita();

        assertEquals(0, fake.totalEnvios());
        assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM codigo_whatsapp", Integer.class));

        mockMvc.perform(get("/api/publico/citas/" + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.telefonoVerificado").value(false))
                .andExpect(jsonPath("$.requiereVerificacionTelefono").value(false));

        esperarError(verificar(token, "123456"), 409, "VERIFICACION_NO_HABILITADA",
                MENSAJE_VERIFICACION_NO_HABILITADA);
        esperarError(reenviar(token), 409, "VERIFICACION_NO_HABILITADA",
                MENSAJE_VERIFICACION_NO_HABILITADA);
        assertEquals(0, fake.totalEnvios());

        SesionPrueba sesionDueno = sesionDuenoBrooklyn();
        SesionPrueba sesionLeo = sesionLeoBarbero();
        mockMvc.perform(get("/api/barbero/agenda").session(sesionLeo.sesion()).param("fecha", "2026-12-21"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.citas[0].telefonoVerificado").value(false));
        MvcResult confirmada = confirmarDueno(citaId, sesionDueno);
        assertEquals(200, confirmada.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(confirmada));
        assertEquals("CONFIRMADA", ApiPruebaSoporte.json(confirmada, "$.estado"));
        assertEquals(false, ApiPruebaSoporte.jsonCrudo(confirmada, "$.telefonoVerificado"));
        assertEquals("CONFIRMADA", estadoCitaBd(citaId));
    }
}
