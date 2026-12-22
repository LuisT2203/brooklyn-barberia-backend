package pe.terandigital.barberia.publico;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.model.Bloqueo;
import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.model.EstadoCita;
import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.RelojMutableConfig;

/**
 * Gestión pública de una cita por token (CU-02, RF-PU-05): detalle y flags según ventana,
 * disponibilidad excluyendo la propia cita, reprogramar (renueva retención solo si PENDIENTE),
 * cancelar con motivo, .ics en UTC, 404 genérico y auditorías con usuario NULL.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(RelojMutableConfig.class)
class GestionCitaPublicaIntegracionTest extends PublicoBaseIntegracionTest {

    // ---------------------------------------------------------------- helpers

    private MvcResult detalle(String token) throws Exception {
        return mockMvc.perform(get("/api/publico/citas/" + token)).andReturn();
    }

    private MvcResult disponibilidadToken(String token, String fecha) throws Exception {
        var req = get("/api/publico/citas/" + token + "/disponibilidad");
        if (fecha != null) {
            req.param("fecha", fecha);
        }
        return mockMvc.perform(req).andReturn();
    }

    private MvcResult reprogramar(String token, String inicio) throws Exception {
        String cuerpo = inicio == null ? "{}" : "{\"inicio\":" + esc(inicio) + "}";
        return mockMvc.perform(post("/api/publico/citas/" + token + "/reprogramar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cuerpo))
                .andReturn();
    }

    private MvcResult cancelar(String token, String cuerpoJson) throws Exception {
        var req = post("/api/publico/citas/" + token + "/cancelar");
        if (cuerpoJson != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(cuerpoJson);
        }
        return mockMvc.perform(req).andReturn();
    }

    private void esperarError(MvcResult resultado, int estado, String codigo, String parteMensaje)
            throws Exception {
        assertEquals(estado, resultado.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(resultado));
        String mensaje = ApiPruebaSoporte.json(resultado, "$.mensaje");
        if (parteMensaje != null) {
            assertTrue(mensaje.contains(parteMensaje), "Mensaje inesperado: " + mensaje);
        }
        if (codigo != null) {
            assertEquals(codigo, ApiPruebaSoporte.json(resultado, "$.codigo"));
        }
    }

    private String estadoCita(Long id) {
        return jdbcTemplate.queryForObject("SELECT estado FROM cita WHERE id = ?", String.class, id);
    }

    // ---------------------------------------------------------------- detalle y flags

    @Test
    void detallePorTokenMuestraDatosSinTelefonoNiIdsYcalculaFlagsSegunVentana() throws Exception {
        String token = crearReservaYToken(
                corte.getId(), leo.getId(), "2026-12-21T16:00", "Ana P.", "987654321");
        Long citaId = idUltimaCita();

        MvcResult resultado = mockMvc.perform(get("/api/publico/citas/" + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.negocio.slug").value("brooklyn"))
                .andExpect(jsonPath("$.negocio.nombre").value("Brooklyn Barbería 2.0"))
                .andExpect(jsonPath("$.negocio.direccion").value("Jr. Castilla 893, Magdalena del Mar, Lima"))
                .andExpect(jsonPath("$.negocio.telefono").value("+51912559429"))
                .andExpect(jsonPath("$.clienteNombre").value("Ana P."))
                .andExpect(jsonPath("$.servicioNombre").value("Corte clásico"))
                .andExpect(jsonPath("$.barberoNombre").value("Leo"))
                .andExpect(jsonPath("$.inicio").value("2026-12-21T16:00"))
                .andExpect(jsonPath("$.fin").value("2026-12-21T16:30"))
                .andExpect(jsonPath("$.estado").value("PENDIENTE"))
                .andExpect(jsonPath("$.precio").value(25.0))
                .andExpect(jsonPath("$.duracionMin").value(30))
                .andExpect(jsonPath("$.retencionHasta").value("2026-12-21T10:25"))
                .andExpect(jsonPath("$.puedeReprogramar").value(true))
                .andExpect(jsonPath("$.puedeCancelar").value(true))
                .andExpect(jsonPath("$.id").doesNotExist())
                .andExpect(jsonPath("$.gestionToken").doesNotExist())
                .andExpect(jsonPath("$.clienteId").doesNotExist())
                .andExpect(jsonPath("$.cliente").doesNotExist())
                .andReturn();
        assertFalse(ApiPruebaSoporte.cuerpo(resultado).contains("987654321"), "sin teléfono del cliente");
        assertFalse(ApiPruebaSoporte.cuerpo(resultado).contains(token), "el token no se repite en el cuerpo");

        // Ventana = inicio - 120 min = 14:00. En el límite exacto (ahora <= límite) todavía se puede.
        reloj.fijar(utc("2026-12-21T14:00"));
        mockMvc.perform(get("/api/publico/citas/" + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.puedeReprogramar").value(true))
                .andExpect(jsonPath("$.puedeCancelar").value(true));

        // Un minuto después de la ventana ya no.
        reloj.fijar(utc("2026-12-21T14:01"));
        mockMvc.perform(get("/api/publico/citas/" + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("PENDIENTE"))
                .andExpect(jsonPath("$.puedeReprogramar").value(false))
                .andExpect(jsonPath("$.puedeCancelar").value(false));

        // CONFIRMADA: sin retención visible y con flags según ventana.
        jdbcTemplate.update("UPDATE cita SET estado = 'CONFIRMADA' WHERE id = ?", citaId);
        reloj.fijar(utc("2026-12-21T10:10"));
        mockMvc.perform(get("/api/publico/citas/" + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("CONFIRMADA"))
                .andExpect(jsonPath("$.retencionHasta").doesNotExist())
                .andExpect(jsonPath("$.puedeReprogramar").value(true))
                .andExpect(jsonPath("$.puedeCancelar").value(true));

        // Estados cerrados: nunca permiten acciones.
        for (String estado : new String[] {"CANCELADA", "EXPIRADA", "COMPLETADA", "NO_ASISTIO", "EN_ATENCION"}) {
            jdbcTemplate.update("UPDATE cita SET estado = ? WHERE id = ?", estado, citaId);
            mockMvc.perform(get("/api/publico/citas/" + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.estado").value(estado))
                    .andExpect(jsonPath("$.puedeReprogramar").value(false))
                    .andExpect(jsonPath("$.puedeCancelar").value(false));
        }
    }

    @Test
    void tokenInvalidoDevuelve404GenericoEnTodosLosEndpoints() throws Exception {
        for (String ruta : new String[] {
                "/api/publico/citas/no-existe",
                "/api/publico/citas/" + "x".repeat(43),
                "/api/publico/citas/no-existe/disponibilidad?fecha=2026-12-22",
                "/api/publico/citas/no-existe/calendario.ics"
        }) {
            mockMvc.perform(get(ruta))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.mensaje").value("Enlace no válido"));
        }
        esperarError(reprogramar("no-existe", "2026-12-22T12:00"), 404, null, "Enlace no válido");
        esperarError(cancelar("no-existe", "{}"), 404, null, "Enlace no válido");
    }

    // ---------------------------------------------------------------- disponibilidad gestión

    @Test
    void disponibilidadDeGestionExcluyeLaPropiaCitaYAplicaReglasPublicas() throws Exception {
        // Cita a las 16:00 (dentro de la ventana a las 10:10) en Leo con Corte clásico (30 min).
        String token = crearReservaYToken(
                corte.getId(), leo.getId(), "2026-12-21T16:00", "Ana P.", "987654321");
        // Otra cita activa a las 17:00 del mismo barbero (otro cliente).
        Cliente otro = guardarCliente(negocio, "Otro", "900000001");
        guardarCita(negocio, otro, leo, corte, local("2026-12-21T17:00"), EstadoCita.CONFIRMADA);

        // La disponibilidad pública normal no ofrece las 16:00 (la ocupa esta cita) ni las 17:00.
        mockMvc.perform(get("/api/publico/b/brooklyn/disponibilidad")
                        .param("fecha", "2026-12-21")
                        .param("servicioId", corte.getId().toString())
                        .param("barberoId", leo.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.horas", not(hasItem("16:00"))))
                .andExpect(jsonPath("$.horas", not(hasItem("17:00"))));

        // La del token excluye la propia cita: 16:00 y 16:30 vuelven a ofrecerse; 17:00 sigue ocupada.
        mockMvc.perform(get("/api/publico/citas/" + token + "/disponibilidad")
                        .param("fecha", "2026-12-21"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fecha").value("2026-12-21"))
                .andExpect(jsonPath("$.horas[0]").value("11:30"))
                .andExpect(jsonPath("$.horas", hasItem("16:00")))
                .andExpect(jsonPath("$.horas", hasItem("16:30")))
                .andExpect(jsonPath("$.horas", not(hasItem("17:00"))))
                .andExpect(jsonPath("$.horas", hasItem("17:30")));

        // Otro día completo (martes 22/12): 22 inicios de 30 min entre 10:00 y 20:30.
        mockMvc.perform(get("/api/publico/citas/" + token + "/disponibilidad")
                        .param("fecha", "2026-12-22"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.horas", hasSize(22)))
                .andExpect(jsonPath("$.horas", hasItem("10:00")))
                .andExpect(jsonPath("$.horas", hasItem("20:30")));

        // Fecha pasada o fuera de horizonte: 200 con lista vacía.
        for (String fecha : new String[] {"2026-12-20", "2027-01-21"}) {
            mockMvc.perform(get("/api/publico/citas/" + token + "/disponibilidad")
                            .param("fecha", fecha))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.horas", hasSize(0)));
        }

        // Fecha faltante o inválida → 400.
        esperarError(disponibilidadToken(token, null), 400, null, "fecha");
        esperarError(disponibilidadToken(token, "2026-13-40"), 400, null, "Solicitud inválida");
    }

    // ---------------------------------------------------------------- reprogramar

    @Test
    void reprogramarPendienteConservaEstadoRenuevaRetencionYaudita() throws Exception {
        String token = crearReservaYToken(
                corte.getId(), leo.getId(), "2026-12-21T16:00", "Ana P.", "987654321");
        Long citaId = idUltimaCita();
        reloj.avanzar(Duration.ofMinutes(5)); // 10:15 Lima

        MvcResult resultado = reprogramar(token, "2026-12-22T15:00");
        assertEquals(200, resultado.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(resultado));
        mockMvc.perform(get("/api/publico/citas/" + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("PENDIENTE"))
                .andExpect(jsonPath("$.inicio").value("2026-12-22T15:00"))
                .andExpect(jsonPath("$.fin").value("2026-12-22T15:30"))
                // Nueva retención = 10:15 + 15 = 10:30.
                .andExpect(jsonPath("$.retencionHasta").value("2026-12-21T10:30"))
                .andExpect(jsonPath("$.puedeReprogramar").value(true))
                .andExpect(jsonPath("$.puedeCancelar").value(true));
        assertFalse(ApiPruebaSoporte.cuerpo(resultado).contains("987654321"));

        // 15:00 del 22/12 en Lima = 20:00 UTC.
        assertEquals(LocalDateTime.of(2026, 12, 22, 20, 0, 0), jdbcTemplate.queryForObject(
                "SELECT inicio FROM cita WHERE id = ?", LocalDateTime.class, citaId));
        assertEquals(LocalDateTime.of(2026, 12, 22, 20, 30, 0), jdbcTemplate.queryForObject(
                "SELECT fin FROM cita WHERE id = ?", LocalDateTime.class, citaId));
        assertEquals(LocalDateTime.of(2026, 12, 21, 15, 30, 0), jdbcTemplate.queryForObject(
                "SELECT retencion_hasta FROM cita WHERE id = ?", LocalDateTime.class, citaId));

        // El horario anterior queda libre hoy y el nuevo queda ocupado el 22/12.
        mockMvc.perform(get("/api/publico/b/brooklyn/disponibilidad")
                        .param("fecha", "2026-12-21")
                        .param("servicioId", corte.getId().toString())
                        .param("barberoId", leo.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.horas", hasItem("16:00")));
        mockMvc.perform(get("/api/publico/b/brooklyn/disponibilidad")
                        .param("fecha", "2026-12-22")
                        .param("servicioId", corte.getId().toString())
                        .param("barberoId", leo.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.horas", not(hasItem("15:00"))));

        // Auditoría pública con usuario NULL y datos del cambio.
        assertEquals("cita.reprogramar_publica", jdbcTemplate.queryForObject(
                "SELECT accion FROM auditoria WHERE entidad = 'cita' AND entidad_id = ? AND accion = 'cita.reprogramar_publica'",
                String.class, citaId));
        assertNull(jdbcTemplate.queryForObject(
                "SELECT usuario_id FROM auditoria WHERE entidad = 'cita' AND entidad_id = ? AND accion = 'cita.reprogramar_publica'",
                Long.class, citaId));
        String datos = jdbcTemplate.queryForObject(
                "SELECT datos_json FROM auditoria WHERE entidad = 'cita' AND entidad_id = ? AND accion = 'cita.reprogramar_publica'",
                String.class, citaId);
        assertTrue(datos.contains("inicioAnterior") && datos.contains("2026-12-22T15:00"));
        assertEquals("PENDIENTE", estadoCita(citaId));
    }

    @Test
    void reprogramarConfirmadaConservaEstadoYNoTocaRetencion() throws Exception {
        String token = crearReservaYToken(
                corte.getId(), leo.getId(), "2026-12-21T16:00", "Ana P.", "987654321");
        Long citaId = idUltimaCita();
        jdbcTemplate.update("UPDATE cita SET estado = 'CONFIRMADA' WHERE id = ?", citaId);
        reloj.avanzar(Duration.ofMinutes(5)); // 10:15 Lima

        // Misma fecha, 16:30 (16:30 - 2h = 14:30 > 10:15: dentro de ventana).
        MvcResult resultado = reprogramar(token, "2026-12-21T16:30");
        assertEquals(200, resultado.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(resultado));
        assertEquals("CONFIRMADA", ApiPruebaSoporte.json(resultado, "$.estado"));
        assertEquals("2026-12-21T16:30", ApiPruebaSoporte.json(resultado, "$.inicio"));
        assertEquals("2026-12-21T17:00", ApiPruebaSoporte.json(resultado, "$.fin"));

        mockMvc.perform(get("/api/publico/citas/" + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("CONFIRMADA"))
                .andExpect(jsonPath("$.inicio").value("2026-12-21T16:30"))
                .andExpect(jsonPath("$.retencionHasta").doesNotExist());

        // La retención original (10:25 Lima = 15:25 UTC) no se tocó.
        assertEquals(LocalDateTime.of(2026, 12, 21, 15, 25, 0), jdbcTemplate.queryForObject(
                "SELECT retencion_hasta FROM cita WHERE id = ?", LocalDateTime.class, citaId));
        assertEquals("CONFIRMADA", estadoCita(citaId));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auditoria WHERE accion = 'cita.reprogramar_publica' AND usuario_id IS NULL",
                Integer.class));

        // El horario anterior (16:00) quedó libre y el nuevo (16:30) está ocupado.
        mockMvc.perform(get("/api/publico/b/brooklyn/disponibilidad")
                        .param("fecha", "2026-12-21")
                        .param("servicioId", corte.getId().toString())
                        .param("barberoId", leo.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.horas", hasItem("16:00")))
                .andExpect(jsonPath("$.horas", not(hasItem("16:30"))));
    }

    @Test
    void reprogramarRechazaFueraDeVentanaEstadosFinalesYHorasNoDisponibles() throws Exception {
        // Fuera de ventana: cita 16:00, ventana hasta 14:00; a las 14:01 ya no se puede.
        String token = crearReservaYToken(
                corte.getId(), leo.getId(), "2026-12-21T16:00", "Ana P.", "987654321");
        reloj.fijar(utc("2026-12-21T14:01"));
        esperarError(reprogramar(token, "2026-12-21T18:00"), 409, "FUERA_DE_VENTANA", "Contacta al negocio");
        esperarError(disponibilidadToken(token, "2026-12-21"), 409, "FUERA_DE_VENTANA", "Contacta al negocio");
        assertEquals("PENDIENTE", estadoCita(idUltimaCita()));

        // Estados no reprogramables.
        reloj.fijar(utc("2026-12-21T10:10"));
        for (String estado : new String[] {"EN_ATENCION", "COMPLETADA", "NO_ASISTIO", "CANCELADA", "EXPIRADA"}) {
            jdbcTemplate.update("UPDATE cita SET estado = ? WHERE id = ?", estado, idUltimaCita());
            esperarError(reprogramar(token, "2026-12-22T15:00"), 409, "ESTADO_NO_PERMITIDO",
                    "No se puede reprogramar una cita en estado " + estado);
            esperarError(disponibilidadToken(token, "2026-12-22"), 409, "ESTADO_NO_PERMITIDO", estado);
        }

        // Hora ocupada, fuera de grilla, antes de antelación, bloqueada y fuera de horizonte.
        String token2 = crearReservaYToken(
                corte.getId(), leo.getId(), "2026-12-21T16:00", "Bruno C.", "900000002");
        Long citaId = idUltimaCita();
        Cliente otro = guardarCliente(negocio, "Otro", "900000001");
        guardarCita(negocio, otro, leo, corte, local("2026-12-21T17:00"), EstadoCita.CONFIRMADA);
        bloqueoRepository.save(new Bloqueo(negocio, leo,
                utc("2026-12-21T18:00"), utc("2026-12-21T19:00"), "Almuerzo"));

        esperarError(reprogramar(token2, "2026-12-21T17:00"), 409, "HORARIO_NO_DISPONIBLE", "no está disponible");
        esperarError(reprogramar(token2, "2026-12-21T16:15"), 409, "HORARIO_NO_DISPONIBLE", null);
        esperarError(reprogramar(token2, "2026-12-21T10:30"), 409, "HORARIO_NO_DISPONIBLE", "anticipación");
        esperarError(reprogramar(token2, "2026-12-21T18:00"), 409, "HORARIO_NO_DISPONIBLE", null);
        esperarError(reprogramar(token2, "2027-01-21T10:00"), 409, "HORARIO_NO_DISPONIBLE", "30 días adelante");
        esperarError(reprogramar(token2, null), 400, null, "inicio");
        assertEquals(LocalDateTime.parse("2026-12-21T16:00"), jdbcTemplate.queryForObject(
                "SELECT inicio FROM cita WHERE id = ?", LocalDateTime.class, citaId)
                .atZone(java.time.ZoneOffset.UTC).withZoneSameInstant(LIMA).toLocalDateTime());
        assertEquals("PENDIENTE", estadoCita(citaId));

        // Sigue pudiendo elegir una hora válida (19:00, después del bloqueo).
        assertEquals(200, reprogramar(token2, "2026-12-21T19:00").getResponse().getStatus());
    }

    @Test
    void reprogramarYdisponibilidadGestionSeBloqueanSiLaAgendaPublicaEstaInactiva() throws Exception {
        String token = crearReservaYToken(
                corte.getId(), leo.getId(), "2026-12-21T16:00", "Ana P.", "987654321");
        negocio.setAgendaPublicaActiva(false);
        negocioRepository.saveAndFlush(negocio);

        esperarError(reprogramar(token, "2026-12-21T17:00"), 409, "AGENDA_INACTIVA",
                "La agenda pública no está activa");
        esperarError(disponibilidadToken(token, "2026-12-21"), 409, "AGENDA_INACTIVA",
                "La agenda pública no está activa");
        // Ver y cancelar la cita existente sigue funcionando con la agenda pausada.
        mockMvc.perform(get("/api/publico/citas/" + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("PENDIENTE"));
        MvcResult cancelada = cancelar(token, "{}");
        assertEquals(200, cancelada.getResponse().getStatus());
        assertEquals("CANCELADA", ApiPruebaSoporte.json(cancelada, "$.estado"));
    }

    // ---------------------------------------------------------------- cancelar

    @Test
    void cancelarDentroDeVentanaLiberaHorarioYaudita() throws Exception {
        String token = crearReservaYToken(
                corte.getId(), leo.getId(), "2026-12-21T16:00", "Ana P.", "987654321");
        Long citaId = idUltimaCita();

        MvcResult resultado = mockMvc.perform(post("/api/publico/citas/" + token + "/cancelar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("CANCELADA"))
                .andExpect(jsonPath("$.puedeReprogramar").value(false))
                .andExpect(jsonPath("$.puedeCancelar").value(false))
                .andExpect(jsonPath("$.retencionHasta").doesNotExist())
                .andReturn();
        assertFalse(ApiPruebaSoporte.cuerpo(resultado).contains("987654321"));

        assertEquals("CANCELADA", estadoCita(citaId));
        assertEquals(LocalDateTime.of(2026, 12, 21, 15, 10, 0), jdbcTemplate.queryForObject(
                "SELECT cancelada_en FROM cita WHERE id = ?", LocalDateTime.class, citaId));
        assertEquals("Cancelada por el cliente", jdbcTemplate.queryForObject(
                "SELECT motivo_cancelacion FROM cita WHERE id = ?", String.class, citaId));
        assertEquals("cita.cancelar_publica", jdbcTemplate.queryForObject(
                "SELECT accion FROM auditoria WHERE entidad = 'cita' AND entidad_id = ? AND accion = 'cita.cancelar_publica'",
                String.class, citaId));
        assertNull(jdbcTemplate.queryForObject(
                "SELECT usuario_id FROM auditoria WHERE entidad = 'cita' AND entidad_id = ? AND accion = 'cita.cancelar_publica'",
                Long.class, citaId));

        // El horario queda libre y el mismo teléfono puede volver a reservar.
        mockMvc.perform(get("/api/publico/b/brooklyn/disponibilidad")
                        .param("fecha", "2026-12-21")
                        .param("servicioId", corte.getId().toString())
                        .param("barberoId", leo.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.horas", hasItem("16:00")));
        mockMvc.perform(postJsonPublico(
                        "/api/publico/b/brooklyn/citas",
                        jsonReserva(corte.getId(), leo.getId(), "2026-12-21T16:00", "Ana P.", "987654321", true)))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/publico/citas/" + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("CANCELADA"))
                .andExpect(jsonPath("$.puedeCancelar").value(false));
    }

    @Test
    void cancelarConMotivoOpcionalYsinCuerpo() throws Exception {
        // Con motivo: se compone "Cancelada por el cliente: <motivo>" (trim).
        String token = crearReservaYToken(
                corte.getId(), leo.getId(), "2026-12-21T16:00", "Ana P.", "900000001");
        Long citaId = idUltimaCita();
        MvcResult conMotivo = cancelar(token, "{\"motivo\":\"  Me surgió un imprevisto  \"}");
        assertEquals(200, conMotivo.getResponse().getStatus());
        assertEquals("Cancelada por el cliente: Me surgió un imprevisto", jdbcTemplate.queryForObject(
                "SELECT motivo_cancelacion FROM cita WHERE id = ?", String.class, citaId));

        // Sin cuerpo (body opcional) y sin Content-Type: motivo por defecto.
        String token2 = crearReservaYToken(
                corte.getId(), leo.getId(), "2026-12-21T17:00", "Bruno C.", "900000002");
        Long citaId2 = idUltimaCita();
        MvcResult sinCuerpo = cancelar(token2, null);
        assertEquals(200, sinCuerpo.getResponse().getStatus());
        assertEquals("Cancelada por el cliente", jdbcTemplate.queryForObject(
                "SELECT motivo_cancelacion FROM cita WHERE id = ?", String.class, citaId2));

        // Motivo demasiado largo → 400 y la cita sigue PENDIENTE.
        String token3 = crearReservaYToken(
                corte.getId(), leo.getId(), "2026-12-21T18:00", "Carla D.", "900000003");
        Long citaId3 = idUltimaCita();
        MvcResult largo = cancelar(token3, "{\"motivo\":\"" + "x".repeat(151) + "\"}");
        esperarError(largo, 400, null, "150");
        assertEquals("PENDIENTE", estadoCita(citaId3));
    }

    @Test
    void cancelarRechazaFueraDeVentanaYEstadosFinales() throws Exception {
        String token = crearReservaYToken(
                corte.getId(), leo.getId(), "2026-12-21T16:00", "Ana P.", "987654321");
        Long citaId = idUltimaCita();

        // Fuera de ventana (16:00 - 2h = 14:00; a las 14:01 ya no).
        reloj.fijar(utc("2026-12-21T14:01"));
        esperarError(cancelar(token, "{}"), 409, "FUERA_DE_VENTANA", "Contacta al negocio");
        assertEquals("PENDIENTE", estadoCita(citaId));

        // Estados finales o en atención: 409 sin cambios.
        reloj.fijar(utc("2026-12-21T10:10"));
        for (String estado : new String[] {"EN_ATENCION", "COMPLETADA", "NO_ASISTIO", "CANCELADA", "EXPIRADA"}) {
            jdbcTemplate.update("UPDATE cita SET estado = ? WHERE id = ?", estado, citaId);
            esperarError(cancelar(token, "{}"), 409, "ESTADO_NO_PERMITIDO",
                    "No se puede cancelar una cita en estado " + estado);
            assertEquals(estado, estadoCita(citaId));
        }
    }

    // ---------------------------------------------------------------- .ics

    @Test
    void calendarioIcsDevuelveEventoEnUtcConDatosY404SiTokenInvalido() throws Exception {
        String token = crearReservaYToken(
                corte.getId(), leo.getId(), "2026-12-21T16:00", "Ana P.", "987654321");

        MvcResult resultado = mockMvc.perform(get("/api/publico/citas/" + token + "/calendario.ics"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/calendar"))
                .andExpect(header().string("Content-Disposition", containsString("attachment")))
                .andExpect(header().string("Content-Disposition", containsString(".ics")))
                .andReturn();
        assertTrue(resultado.getResponse().getContentType().toLowerCase().contains("charset=utf-8"));

        String ics = new String(resultado.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        // 16:00 Lima = 21:00 UTC; 16:30 Lima = 21:30 UTC.
        assertTrue(ics.contains("BEGIN:VCALENDAR\r\n"));
        assertTrue(ics.contains("BEGIN:VEVENT\r\n"));
        assertTrue(ics.contains("UID:" + token + "@brooklyn\r\n"));
        assertTrue(ics.contains("DTSTAMP:20261221T151000Z\r\n"));
        assertTrue(ics.contains("DTSTART:20261221T210000Z\r\n"));
        assertTrue(ics.contains("DTEND:20261221T213000Z\r\n"));
        assertTrue(ics.contains("SUMMARY:Corte clásico en Brooklyn Barbería 2.0\r\n"));
        assertTrue(ics.contains("LOCATION:Jr. Castilla 893\\, Magdalena del Mar\\, Lima\r\n"));
        assertTrue(ics.contains("STATUS:TENTATIVE\r\n"));
        assertTrue(ics.contains("END:VEVENT\r\n"));
        assertTrue(ics.contains("END:VCALENDAR\r\n"));
        assertFalse(ics.contains("987654321"));
        String desplegado = ics.replace("\r\n ", "");
        assertTrue(desplegado.contains("URL:http://localhost/b/brooklyn/cita/" + token),
                "el .ics debe incluir el link de gestión de la cita");

        mockMvc.perform(get("/api/publico/citas/invalido/calendario.ics"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.mensaje").value("Enlace no válido"));
        assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM cita", Integer.class));
    }
}
