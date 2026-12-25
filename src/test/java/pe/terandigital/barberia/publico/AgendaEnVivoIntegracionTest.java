package pe.terandigital.barberia.publico;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.model.Bloqueo;
import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.model.EstadoCita;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.RelojMutableConfig;

/**
 * Agenda p�blica en vivo: misma fuente que la TV (citas de hoy CONFIRMADA/EN_ATENCION y
 * barberos activos), pero sin token ni datos de clientes. Calcula libre/atendiendo/ocupado/
 * bloqueado/fuera de horario, pr�xima cita, hora estimada y progreso, y responde no-store.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(RelojMutableConfig.class)
class AgendaEnVivoIntegracionTest extends PublicoBaseIntegracionTest {

    private static final String URL = "/api/publico/b/brooklyn/agenda-en-vivo";

    @Test
    void muestraEstadosEnVivoSinExponerDatosDeClientes() throws Exception {
        Cliente juan = guardarCliente(negocio, "Juan P�rez L�pez", "900000011");
        Cliente diego = guardarCliente(negocio, "Diego Morales", "900000012");
        Cliente mario = guardarCliente(negocio, "Mario Silva", "900000013");

        LocalDateTime hoy = LocalDateTime.of(2026, 12, 21, 0, 0);
        // Leo: EN_ATENCION 10:00-10:30 (corte 30 min); ahora 10:10 -> 33 %.
        guardarCita(negocio, juan, leo, corte, hoy.withHour(10), EstadoCita.EN_ATENCION);
        guardarCita(negocio, mario, leo, corte, hoy.withHour(11), EstadoCita.CONFIRMADA);
        // Dani: CONFIRMADA 10:00-10:30 -> OCUPADO; no debe figurar como EN_ATENCION.
        guardarCita(negocio, diego, dani, corte, hoy.withHour(10), EstadoCita.CONFIRMADA);
        // Santi: libre; su cita completada de 10:00 no cuenta y tiene una confirmada a las 11:00.
        guardarCita(negocio, juan, santi, corte, hoy.withHour(10), EstadoCita.COMPLETADA);
        guardarCita(negocio, mario, santi, fade, hoy.withHour(11), EstadoCita.CONFIRMADA);

        MvcResult r = getPublico(URL);
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(URL))
                .andExpect(header().string("Cache-Control", containsString("no-store")));
        assertEquals(200, ApiPruebaSoporte.estado(r), ApiPruebaSoporte.cuerpo(r));

        assertEquals("2026-12-21", ApiPruebaSoporte.json(r, "$.fecha"));
        assertEquals("2026-12-21T10:10", ApiPruebaSoporte.json(r, "$.horaActual"));
        assertEquals(true, ApiPruebaSoporte.jsonCrudo(r, "$.abierto"));
        assertEquals(true, ApiPruebaSoporte.jsonCrudo(r, "$.agendaPublicaActiva"));

        List<String> nombres = ApiPruebaSoporte.jsonCrudo(r, "$.barberos[*].nombre");
        assertEquals(List.of("Leo", "Dani", "Santi"), nombres, "solo barberos activos y en orden");

        assertEquals("EN_ATENCION", ApiPruebaSoporte.json(r, "$.barberos[0].estado"));
        assertEquals(false, ApiPruebaSoporte.jsonCrudo(r, "$.barberos[0].disponibleAhora"));
        assertEquals("2026-12-21T10:30", ApiPruebaSoporte.json(r, "$.barberos[0].ocupadoHasta"));
        assertEquals("2026-12-21T11:00", ApiPruebaSoporte.json(r, "$.barberos[0].proximaCita"));
        assertEquals(33, ((Number) ApiPruebaSoporte.jsonCrudo(r, "$.barberos[0].progreso")).intValue());

        assertEquals("OCUPADO", ApiPruebaSoporte.json(r, "$.barberos[1].estado"));
        assertEquals(false, ApiPruebaSoporte.jsonCrudo(r, "$.barberos[1].disponibleAhora"));
        assertEquals("2026-12-21T10:30", ApiPruebaSoporte.json(r, "$.barberos[1].ocupadoHasta"));
        assertEquals(33, ((Number) ApiPruebaSoporte.jsonCrudo(r, "$.barberos[1].progreso")).intValue());

        assertEquals("LIBRE", ApiPruebaSoporte.json(r, "$.barberos[2].estado"));
        assertEquals(true, ApiPruebaSoporte.jsonCrudo(r, "$.barberos[2].disponibleAhora"));
        assertNull(ApiPruebaSoporte.jsonCrudo(r, "$.barberos[2].ocupadoHasta"));
        assertEquals("2026-12-21T11:00", ApiPruebaSoporte.json(r, "$.barberos[2].proximaCita"));
        assertNull(ApiPruebaSoporte.jsonCrudo(r, "$.barberos[2].progreso"));

        String cuerpo = ApiPruebaSoporte.cuerpo(r);
        for (String prohibido : List.of(
                "Juan", "P�rez", "Diego", "Mario", "900000011", "900000012", "900000013",
                "Corte cl�sico", "Corte fade", "\"cliente\"", "\"servicio\"", "\"citaId\"",
                "gestionToken", "telefono", "notas")) {
            assertFalse(cuerpo.contains(prohibido), "la agenda p�blica no debe exponer: " + prohibido);
        }
        assertTrue(cuerpo.contains("\"barberos\""));
    }

    @Test
    void fueraDeHorarioYBloqueoSeReflejanSinInventarDisponibilidad() throws Exception {
        // Lunes 22:00 en Lima: negocio cerrado.
        reloj.fijar(instanteLocal("2026-12-21T22:00"));
        MvcResult cerrado = getPublico(URL);
        assertEquals(200, ApiPruebaSoporte.estado(cerrado), ApiPruebaSoporte.cuerpo(cerrado));
        assertEquals(false, ApiPruebaSoporte.jsonCrudo(cerrado, "$.abierto"));
        for (int i = 0; i < 3; i++) {
            assertEquals("FUERA_DE_HORARIO",
                    ApiPruebaSoporte.json(cerrado, "$.barberos[" + i + "].estado"));
            assertEquals(false, ApiPruebaSoporte.jsonCrudo(cerrado, "$.barberos[" + i + "].disponibleAhora"));
        }

        // Lunes 10:10 en Lima con bloqueo de Santi de 10:00 a 10:30.
        reloj.fijar(RelojMutableConfig.BASE);
        bloqueoRepository.save(new Bloqueo(
                negocio, santi, instanteLocal("2026-12-21T10:00"),
                instanteLocal("2026-12-21T10:30"), "Descanso"));

        MvcResult bloqueado = getPublico(URL);
        assertEquals(200, ApiPruebaSoporte.estado(bloqueado), ApiPruebaSoporte.cuerpo(bloqueado));
        assertEquals("BLOQUEADO", ApiPruebaSoporte.json(bloqueado, "$.barberos[2].estado"));
        assertEquals("2026-12-21T10:30", ApiPruebaSoporte.json(bloqueado, "$.barberos[2].ocupadoHasta"));
        assertEquals(false, ApiPruebaSoporte.jsonCrudo(bloqueado, "$.barberos[2].disponibleAhora"));
        assertEquals("LIBRE", ApiPruebaSoporte.json(bloqueado, "$.barberos[0].estado"));
        assertEquals("LIBRE", ApiPruebaSoporte.json(bloqueado, "$.barberos[1].estado"));

        // Un bloqueo de todo el negocio (feriado) cierra el local aunque el horario siga vigente.
        bloqueoRepository.save(new Bloqueo(
                negocio, null, instanteLocal("2026-12-21T10:00"),
                instanteLocal("2026-12-21T10:30"), "Feriado"));
        MvcResult feriado = getPublico(URL);
        assertEquals(200, ApiPruebaSoporte.estado(feriado), ApiPruebaSoporte.cuerpo(feriado));
        assertEquals(false, ApiPruebaSoporte.jsonCrudo(feriado, "$.abierto"));
        for (int i = 0; i < 3; i++) {
            assertEquals("FUERA_DE_HORARIO",
                    ApiPruebaSoporte.json(feriado, "$.barberos[" + i + "].estado"));
        }
    }
}
