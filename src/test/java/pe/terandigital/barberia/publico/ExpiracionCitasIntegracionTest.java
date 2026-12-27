package pe.terandigital.barberia.publico;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.model.EstadoCita;
import pe.terandigital.barberia.service.ExpiracionCitasService;
import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte.SesionPrueba;
import pe.terandigital.barberia.soporte.RelojMutableConfig;

/**
 * Job de expiración de reservas públicas: PENDIENTE vencida → EXPIRADA (libera horario y
 * audita con usuario NULL), CONFIRMADA no expira, el dueño lista y confirma la reserva pública
 * PENDIENTE desde la agenda y eso la saca del job.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(RelojMutableConfig.class)
class ExpiracionCitasIntegracionTest extends PublicoBaseIntegracionTest {

    @Autowired
    private ExpiracionCitasService expiracionCitasService;

    @Test
    void expiraPendienteVencidaLiberaHorarioYauditaConUsuarioNull() throws Exception {
        String token = crearReservaYToken(
                corte.getId(), leo.getId(), "2026-12-21T12:00", "Ana P.", "987654321");
        Long citaId = idUltimaCita();

        // Retención = 10:10 + 15 = 10:25. Antes de las 10:25 no expira.
        assertEquals(0, expiracionCitasService.expirarVencidas());
        reloj.avanzar(Duration.ofMinutes(14));
        assertEquals(0, expiracionCitasService.expirarVencidas());
        assertEquals("PENDIENTE", estadoCita(citaId));

        // A las 10:25 exactas (límite inclusive) pasa a EXPIRADA.
        reloj.avanzar(Duration.ofMinutes(1));
        assertEquals(1, expiracionCitasService.expirarVencidas());
        assertEquals("EXPIRADA", estadoCita(citaId));
        assertEquals(LocalDateTime.of(2026, 12, 21, 15, 25, 0), jdbcTemplate.queryForObject(
                "SELECT actualizado_en FROM cita WHERE id = ?", LocalDateTime.class, citaId));

        assertEquals("cita.expirar", jdbcTemplate.queryForObject(
                "SELECT accion FROM auditoria WHERE entidad = 'cita' AND entidad_id = ? AND accion = 'cita.expirar'",
                String.class, citaId));
        assertNull(jdbcTemplate.queryForObject(
                "SELECT usuario_id FROM auditoria WHERE entidad = 'cita' AND entidad_id = ? AND accion = 'cita.expirar'",
                Long.class, citaId));
        String datos = jdbcTemplate.queryForObject(
                "SELECT datos_json FROM auditoria WHERE entidad = 'cita' AND entidad_id = ? AND accion = 'cita.expirar'",
                String.class, citaId);
        assertTrue(datos.contains("EXPIRADA") && datos.contains("PENDIENTE"));

        // El horario queda libre en la disponibilidad pública y en la del dueño.
        mockMvc.perform(get("/api/publico/b/brooklyn/disponibilidad")
                        .param("fecha", "2026-12-21")
                        .param("servicioId", corte.getId().toString())
                        .param("barberoId", leo.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.horas", hasItem("12:00")));

        SesionPrueba admin = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");
        mockMvc.perform(get("/api/admin/disponibilidad")
                        .session(admin.sesion())
                        .param("fecha", "2026-12-21")
                        .param("servicioId", corte.getId().toString())
                        .param("barberoId", leo.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.horas", hasItem("12:00")));

        // El detalle por token queda EXPIRADO sin acciones ni retención visible.
        mockMvc.perform(get("/api/publico/citas/" + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("EXPIRADA"))
                .andExpect(jsonPath("$.puedeReprogramar").value(false))
                .andExpect(jsonPath("$.puedeCancelar").value(false))
                .andExpect(jsonPath("$.retencionHasta").doesNotExist());

        // Volver a ejecutar no expira nada más (idempotente).
        assertEquals(0, expiracionCitasService.expirarVencidas());

        // El mismo teléfono puede reservar de nuevo el horario liberado (EXPIRADA no cuenta para el tope).
        mockMvc.perform(postJsonPublico(
                        "/api/publico/b/brooklyn/citas",
                        jsonReserva(corte.getId(), leo.getId(), "2026-12-21T12:00", "Ana P.", "987654321", true)))
                .andExpect(status().isCreated());
    }

    @Test
    void confirmadaYpendienteNoVencidaNoSeExpiran() throws Exception {
        // PENDIENTE que vence a las 10:25 (Leo 12:00).
        String tokenPendiente = crearReservaYToken(
                corte.getId(), leo.getId(), "2026-12-21T12:00", "Ana P.", "900000001");
        Long idPendiente = idUltimaCita();

        // CONFIRMADA con retención vencible (Dani 12:00) — aunque conserve retencion_hasta, no expira.
        crearReservaYToken(corte.getId(), dani.getId(), "2026-12-21T12:00", "Bruno C.", "900000002");
        Long idConfirmada = idUltimaCita();
        jdbcTemplate.update("UPDATE cita SET estado = 'CONFIRMADA' WHERE id = ?", idConfirmada);

        // Cita manual ADMIN confirmada sin retención (Leo 13:00).
        Cliente clienteManual = guardarCliente(negocio, "Manual", "900000003");
        Cita manual = guardarCita(negocio, clienteManual, leo, corte,
                local("2026-12-21T13:00"), EstadoCita.CONFIRMADA);

        // Otra PENDIENTE que vence a las 10:25 (Leo 13:30, toca borde con la manual).
        crearReservaYToken(corte.getId(), leo.getId(), "2026-12-21T13:30", "Carla D.", "900000004");
        Long idPendiente2 = idUltimaCita();

        // A las 10:15 todavía no vence ninguna.
        reloj.avanzar(Duration.ofMinutes(5));
        assertEquals(0, expiracionCitasService.expirarVencidas());
        assertEquals("PENDIENTE", estadoCita(idPendiente));
        assertEquals("PENDIENTE", estadoCita(idPendiente2));

        // A las 10:26 vencen las dos PENDIENTE; la CONFIRMADA y la manual quedan intactas.
        reloj.avanzar(Duration.ofMinutes(11));
        assertEquals(2, expiracionCitasService.expirarVencidas());
        assertEquals("EXPIRADA", estadoCita(idPendiente));
        assertEquals("EXPIRADA", estadoCita(idPendiente2));
        assertEquals("CONFIRMADA", estadoCita(idConfirmada));
        assertEquals("CONFIRMADA", estadoCita(manual.getId()));
        assertEquals(2, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auditoria WHERE accion = 'cita.expirar'", Integer.class));

        mockMvc.perform(get("/api/publico/citas/" + tokenPendiente))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("EXPIRADA"));
    }

    @Test
    void duenoListaYconfirmaCitaPublicaPendienteYDejaDeExpiar() throws Exception {
        String token = crearReservaYToken(
                corte.getId(), leo.getId(), "2026-12-21T12:00", "Ana P.", "987654321");
        Long citaId = idUltimaCita();
        Long clienteId = jdbcTemplate.queryForObject(
                "SELECT cliente_id FROM cita WHERE id = ?", Long.class, citaId);

        SesionPrueba dueno = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");

        // La agenda del dueño lista la cita pública PENDIENTE con retención y sin gestion_token.
        MvcResult agendaDueno = mockMvc.perform(get("/api/admin/agenda")
                        .session(dueno.sesion())
                        .param("fecha", "2026-12-21"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.citas[0].id").value(citaId))
                .andExpect(jsonPath("$.citas[0].estado").value("PENDIENTE"))
                .andExpect(jsonPath("$.citas[0].origen").value("PUBLICA"))
                .andExpect(jsonPath("$.citas[0].retencionHasta").value("2026-12-21T10:25"))
                .andExpect(jsonPath("$.citas[0].cliente.telefono").value("+51987654321"))
                .andReturn();
        String cuerpoAgenda = ApiPruebaSoporte.cuerpo(agendaDueno);
        assertEquals(false, cuerpoAgenda.contains("gestionToken") || cuerpoAgenda.contains(token),
                "la agenda del dueño nunca expone el token de gestión");

        // La agenda del barbero también la lista, sin teléfono ni token.
        SesionPrueba sesionLeo = ApiPruebaSoporte.iniciarSesion(mockMvc, "leo@brooklyn.pe", "Barbero2026!");
        MvcResult agendaBarbero = mockMvc.perform(get("/api/barbero/agenda")
                        .session(sesionLeo.sesion())
                        .param("fecha", "2026-12-21"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.citas[0].id").value(citaId))
                .andExpect(jsonPath("$.citas[0].estado").value("PENDIENTE"))
                .andExpect(jsonPath("$.citas[0].cliente.telefono").doesNotExist())
                .andReturn();
        String cuerpoBarbero = ApiPruebaSoporte.cuerpo(agendaBarbero);
        assertEquals(false, cuerpoBarbero.contains("987654321") || cuerpoBarbero.contains(token));

        // Mientras está PENDIENTE ocupa el horario también para la disponibilidad del dueño.
        mockMvc.perform(get("/api/admin/disponibilidad")
                        .session(dueno.sesion())
                        .param("fecha", "2026-12-21")
                        .param("servicioId", corte.getId().toString())
                        .param("barberoId", leo.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.horas", not(hasItem("12:00"))));

        // El dueño confirma desde el panel cuando el cliente ya verificó su teléfono
        // (el bloqueo y la verificación OTP se prueban en la suite de WhatsApp).
        jdbcTemplate.update("UPDATE cliente SET telefono_verificado_en = ? WHERE id = ?",
                LocalDateTime.of(2026, 12, 21, 15, 10, 0), clienteId);

        // El dueño confirma desde el panel (acción ya existente).
        mockMvc.perform(ApiPruebaSoporte.conCsrf(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                                .post("/api/admin/citas/" + citaId + "/confirmar")
                                .session(dueno.sesion())
                                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                                .content("{}"),
                        dueno.csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("CONFIRMADA"))
                .andExpect(jsonPath("$.retencionHasta").value("2026-12-21T10:25"));

        // Pasan horas: el job no la expira porque ya está CONFIRMADA.
        reloj.avanzar(Duration.ofHours(3));
        assertEquals(0, expiracionCitasService.expirarVencidas());
        assertEquals("CONFIRMADA", estadoCita(citaId));

        mockMvc.perform(get("/api/publico/citas/" + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("CONFIRMADA"))
                .andExpect(jsonPath("$.retencionHasta").doesNotExist())
                .andExpect(jsonPath("$.puedeReprogramar").value(false))
                .andExpect(jsonPath("$.puedeCancelar").value(false));

        assertEquals("cita.confirmar", jdbcTemplate.queryForObject(
                "SELECT accion FROM auditoria WHERE entidad = 'cita' AND entidad_id = ? AND accion = 'cita.confirmar'",
                String.class, citaId));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auditoria WHERE accion = 'cita.confirmar' AND usuario_id IS NOT NULL",
                Integer.class));
        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auditoria WHERE accion = 'cita.expirar'", Integer.class));
        assertEquals(clienteId, jdbcTemplate.queryForObject(
                "SELECT cliente_id FROM cita WHERE id = ?", Long.class, citaId));
    }

    private String estadoCita(Long citaId) {
        return jdbcTemplate.queryForObject("SELECT estado FROM cita WHERE id = ?", String.class, citaId);
    }
}
