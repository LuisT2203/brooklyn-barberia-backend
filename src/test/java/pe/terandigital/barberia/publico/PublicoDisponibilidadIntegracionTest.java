package pe.terandigital.barberia.publico;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.model.Bloqueo;
import pe.terandigital.barberia.util.TiempoNegocio;
import pe.terandigital.barberia.model.EstadoCita;
import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.RelojMutableConfig;

import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.model.HorarioBarbero;
import pe.terandigital.barberia.model.HorarioNegocio;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.model.Servicio;
/**
 * Disponibilidad pública (RF-PU-03, RN-02): antelación, horizonte, granularidad, horario,
 * bloqueos y citas activas reales (incluye PENDIENTE); validaciones y agenda inactiva.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(RelojMutableConfig.class)
class PublicoDisponibilidadIntegracionTest extends PublicoBaseIntegracionTest {

    private MvcResult disponibilidad(String slug, String fecha, Long servicioId, Long barberoId) throws Exception {
        var req = get("/api/publico/b/" + slug + "/disponibilidad");
        if (fecha != null) {
            req.param("fecha", fecha);
        }
        if (servicioId != null) {
            req.param("servicioId", servicioId.toString());
        }
        if (barberoId != null) {
            req.param("barberoId", barberoId.toString());
        }
        return mockMvc.perform(req).andReturn();
    }

    private MvcResult disponibilidadOk(String fecha, Long servicioId, Long barberoId) throws Exception {
        return mockMvc.perform(get("/api/publico/b/brooklyn/disponibilidad")
                        .param("fecha", fecha)
                        .param("servicioId", servicioId.toString())
                        .param("barberoId", barberoId.toString()))
                .andExpect(status().isOk())
                .andReturn();
    }

    @Test
    void respetaAntelacionBloqueosYConsideraCitasActivasIncluidaPendiente() throws Exception {
        // Lunes 21/12/2026 10:10 Lima: con antelación 60 empieza a las 11:30 (grilla de 30).
        Cliente cliente = guardarCliente(negocio, "Cliente Prueba", "911111111");
        // PENDIENTE ocupa; CONFIRMADA ocupa; COMPLETADA y CANCELADA no ocupan.
        guardarCita(negocio, cliente, leo, corte, local("2026-12-21T12:00"), EstadoCita.PENDIENTE);
        guardarCita(negocio, cliente, leo, corte, local("2026-12-21T13:00"), EstadoCita.CONFIRMADA);
        guardarCita(negocio, cliente, leo, corte, local("2026-12-21T14:00"), EstadoCita.COMPLETADA);
        guardarCita(negocio, cliente, leo, corte, local("2026-12-21T15:00"), EstadoCita.CANCELADA);
        // Bloqueo de negocio 16:00–17:00, de Leo 17:30–18:00, de Dani 18:30–19:00 (no afecta a Leo).
        bloqueoRepository.save(new Bloqueo(negocio, null,
                utc("2026-12-21T16:00"), utc("2026-12-21T17:00"), "Feriado"));
        bloqueoRepository.save(new Bloqueo(negocio, leo,
                utc("2026-12-21T17:30"), utc("2026-12-21T18:00"), "Descanso Leo"));
        bloqueoRepository.save(new Bloqueo(negocio, dani,
                utc("2026-12-21T18:30"), utc("2026-12-21T19:00"), "Descanso Dani"));

        MvcResult resultado = mockMvc.perform(get("/api/publico/b/brooklyn/disponibilidad")
                        .param("fecha", "2026-12-21")
                        .param("servicioId", corte.getId().toString())
                        .param("barberoId", leo.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fecha").value("2026-12-21"))
                // 19 inicios posibles (11:30–20:30) menos 12:00/13:00 ocupados, 16:00/16:30
                // bloqueados por el negocio y 17:30 bloqueado para Leo = 14.
                .andExpect(jsonPath("$.horas", hasSize(14)))
                .andExpect(jsonPath("$.horas[0]").value("11:30"))
                .andExpect(jsonPath("$.horas[13]").value("20:30"))
                .andExpect(jsonPath("$.horas", hasItem("11:30")))
                .andExpect(jsonPath("$.horas", hasItem("14:00")))
                .andExpect(jsonPath("$.horas", hasItem("15:00")))
                .andExpect(jsonPath("$.horas", hasItem("17:00")))
                .andExpect(jsonPath("$.horas", hasItem("18:00")))
                .andExpect(jsonPath("$.horas", hasItem("18:30")))
                .andExpect(jsonPath("$.horas", not(hasItem("11:00"))))
                .andExpect(jsonPath("$.horas", not(hasItem("12:00"))))
                .andExpect(jsonPath("$.horas", not(hasItem("13:00"))))
                .andExpect(jsonPath("$.horas", not(hasItem("16:00"))))
                .andExpect(jsonPath("$.horas", not(hasItem("16:30"))))
                .andExpect(jsonPath("$.horas", not(hasItem("17:30"))))
                .andReturn();
        assertEquals(200, resultado.getResponse().getStatus());

        // Dani no tiene las citas ni los bloqueos de Leo: a las 12:00 está libre.
        mockMvc.perform(get("/api/publico/b/brooklyn/disponibilidad")
                        .param("fecha", "2026-12-21")
                        .param("servicioId", corte.getId().toString())
                        .param("barberoId", dani.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.horas", hasItem("12:00")))
                .andExpect(jsonPath("$.horas", hasItem("13:00")))
                .andExpect(jsonPath("$.horas", not(hasItem("18:30"))));

        // Cambiar antelación a 0: el primer hueco de hoy pasa a ser 10:30 (10:00 ya pasó).
        negocio.setAntelacionMinimaMin(0);
        negocioRepository.saveAndFlush(negocio);
        MvcResult sinAntelacion = disponibilidadOk("2026-12-21", corte.getId(), leo.getId());
        List<String> horas = ApiPruebaSoporte.jsonCrudo(sinAntelacion, "$.horas");
        assertEquals("10:30", horas.get(0));
        assertEquals(false, horas.contains("10:00"));

        // Granularidad 60: solo inicios en punto.
        negocio.setGranularidadMin(60);
        negocioRepository.saveAndFlush(negocio);
        MvcResult granular60 = disponibilidadOk("2026-12-21", corte.getId(), leo.getId());
        List<String> horas60 = ApiPruebaSoporte.jsonCrudo(granular60, "$.horas");
        assertEquals(true, horas60.contains("11:00"));
        assertEquals(false, horas60.contains("11:30"));
        assertEquals(false, horas60.contains("20:30"));
        assertEquals(true, horas60.contains("20:00"));
    }

    @Test
    void respetaHorizonteYDiasSinHorasDevuelveListaVacia() throws Exception {
        // Horizonte 30: hoy+30 (2027-01-20) permite; hoy+31 (2027-01-21) no.
        MvcResult limite = disponibilidadOk("2027-01-20", corte.getId(), leo.getId());
        List<String> horasLimite = ApiPruebaSoporte.jsonCrudo(limite, "$.horas");
        assertEquals(22, horasLimite.size());
        assertEquals("10:00", horasLimite.get(0));
        assertEquals("20:30", horasLimite.get(horasLimite.size() - 1));

        mockMvc.perform(get("/api/publico/b/brooklyn/disponibilidad")
                        .param("fecha", "2027-01-21")
                        .param("servicioId", corte.getId().toString())
                        .param("barberoId", leo.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fecha").value("2027-01-21"))
                .andExpect(jsonPath("$.horas", hasSize(0)));

        // Fecha pasada (domingo 20/12/2026) → vacío.
        mockMvc.perform(get("/api/publico/b/brooklyn/disponibilidad")
                        .param("fecha", "2026-12-20")
                        .param("servicioId", corte.getId().toString())
                        .param("barberoId", leo.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.horas", hasSize(0)));

        // Día cerrado: borrar el horario del negocio del martes 22/12/2026.
        jdbcTemplate.update("DELETE FROM horario_negocio WHERE negocio_id = ? AND dia_semana = 2", negocio.getId());
        mockMvc.perform(get("/api/publico/b/brooklyn/disponibilidad")
                        .param("fecha", "2026-12-22")
                        .param("servicioId", corte.getId().toString())
                        .param("barberoId", leo.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.horas", hasSize(0)));

        // Barbero sin horario ese día (miércoles 23/12/2026): vacío aunque el negocio abra.
        jdbcTemplate.update(
                "DELETE FROM horario_barbero WHERE barbero_id = ? AND dia_semana = 3", santi.getId());
        mockMvc.perform(get("/api/publico/b/brooklyn/disponibilidad")
                        .param("fecha", "2026-12-23")
                        .param("servicioId", fade.getId().toString())
                        .param("barberoId", santi.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.horas", hasSize(0)));
    }

    @Test
    void respetaLosTramosPartidosDelNegocioYDelBarbero() throws Exception {
        // Martes 22/12/2026: el negocio solo abre 10:00–13:00 y 15:00–18:00; Leo hasta 17:00.
        jdbcTemplate.update("DELETE FROM horario_negocio WHERE negocio_id = ? AND dia_semana = 2", negocio.getId());
        jdbcTemplate.update("DELETE FROM horario_barbero WHERE barbero_id = ? AND dia_semana = 2", leo.getId());
        horarioNegocioRepository.save(new pe.terandigital.barberia.model.HorarioNegocio(
                negocio, 2, LocalTime.of(10, 0), LocalTime.of(13, 0)));
        horarioNegocioRepository.save(new pe.terandigital.barberia.model.HorarioNegocio(
                negocio, 2, LocalTime.of(15, 0), LocalTime.of(18, 0)));
        horarioBarberoRepository.save(new pe.terandigital.barberia.model.HorarioBarbero(
                negocio, leo, 2, LocalTime.of(10, 0), LocalTime.of(17, 0)));

        MvcResult resultado = disponibilidadOk("2026-12-22", corte.getId(), leo.getId());
        List<String> horas = ApiPruebaSoporte.jsonCrudo(resultado, "$.horas");
        // 10:00..12:30 (6) + 15:00..16:30 (4) = 10
        assertEquals(10, horas.size());
        assertEquals("10:00", horas.get(0));
        assertEquals("12:30", horas.get(5));
        assertEquals("15:00", horas.get(6));
        assertEquals("16:30", horas.get(9));
    }

    @Test
    void validaParametrosServicioBarberoHabilitacionYAislamiento() throws Exception {
        // Parámetros faltantes / fecha inválida.
        mockMvc.perform(get("/api/publico/b/brooklyn/disponibilidad"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensaje")
                        .value("Los parámetros fecha, servicioId y barberoId son obligatorios"));
        mockMvc.perform(get("/api/publico/b/brooklyn/disponibilidad")
                        .param("fecha", "2026-13-40")
                        .param("servicioId", corte.getId().toString())
                        .param("barberoId", leo.getId().toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensaje").value("Solicitud inválida"));

        // Barbero no habilitado para el servicio (Dani no hace fade) → 400.
        mockMvc.perform(get("/api/publico/b/brooklyn/disponibilidad")
                        .param("fecha", "2026-12-22")
                        .param("servicioId", fade.getId().toString())
                        .param("barberoId", dani.getId().toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensaje").value("El barbero no realiza este servicio"));

        // Servicio inactivo y barbero inactivo → 400.
        mockMvc.perform(get("/api/publico/b/brooklyn/disponibilidad")
                        .param("fecha", "2026-12-22")
                        .param("servicioId", servicioInactivo.getId().toString())
                        .param("barberoId", leo.getId().toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensaje").value("El servicio no está activo"));
        mockMvc.perform(get("/api/publico/b/brooklyn/disponibilidad")
                        .param("fecha", "2026-12-22")
                        .param("servicioId", corte.getId().toString())
                        .param("barberoId", inactivo.getId().toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensaje").value("El barbero no está activo"));

        // Inexistentes o de otro negocio → 404 sin revelar cuál.
        mockMvc.perform(get("/api/publico/b/brooklyn/disponibilidad")
                        .param("fecha", "2026-12-22")
                        .param("servicioId", "99999")
                        .param("barberoId", leo.getId().toString()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.mensaje").value("Servicio no encontrado"));
        mockMvc.perform(get("/api/publico/b/brooklyn/disponibilidad")
                        .param("fecha", "2026-12-22")
                        .param("servicioId", corte.getId().toString())
                        .param("barberoId", "99999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.mensaje").value("Barbero no encontrado"));
        mockMvc.perform(get("/api/publico/b/brooklyn/disponibilidad")
                        .param("fecha", "2026-12-22")
                        .param("servicioId", servicioOtro.getId().toString())
                        .param("barberoId", leo.getId().toString()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/publico/b/brooklyn/disponibilidad")
                        .param("fecha", "2026-12-22")
                        .param("servicioId", corte.getId().toString())
                        .param("barberoId", barberoOtro.getId().toString()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/publico/b/inexistente/disponibilidad")
                        .param("fecha", "2026-12-22")
                        .param("servicioId", corte.getId().toString())
                        .param("barberoId", leo.getId().toString()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.mensaje").value("Negocio no encontrado"));
    }

    @Test
    void agendaPublicaInactivaDevuelve409ConMensajeYcodigo() throws Exception {
        negocio.setAgendaPublicaActiva(false);
        negocioRepository.saveAndFlush(negocio);

        mockMvc.perform(get("/api/publico/b/brooklyn/disponibilidad")
                        .param("fecha", "2026-12-22")
                        .param("servicioId", corte.getId().toString())
                        .param("barberoId", leo.getId().toString()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.mensaje").value("La agenda pública no está activa"))
                .andExpect(jsonPath("$.codigo").value("AGENDA_INACTIVA"))
                // El catálogo sigue disponible para que la landing muestre "Reservas en línea pausadas".
                .andExpect(jsonPath("$.horas").doesNotExist());
    }
}
