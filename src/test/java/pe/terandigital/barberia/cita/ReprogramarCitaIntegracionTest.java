package pe.terandigital.barberia.cita;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.model.Bloqueo;
import pe.terandigital.barberia.util.TiempoNegocio;
import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.model.Servicio;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte.SesionPrueba;
import pe.terandigital.barberia.soporte.BaseIntegracionTest;

import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.model.EstadoCita;
/**
 * Reprogramación manual de citas: permitida desde PENDIENTE/CONFIRMADA, conserva estado y
 * snapshots, valida horario/bloqueos/solape (excluyendo la propia cita), mismo flujo de cruce con
 * aviso "aún no llega" y 409 en estados finales o EN_ATENCION.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ReprogramarCitaIntegracionTest extends BaseIntegracionTest {

    private static final Instant AHORA = Instant.parse("2026-12-21T15:10:00Z"); // lunes 10:10 Lima
    private static final ZoneId LIMA = ZoneId.of("America/Lima");

    @TestConfiguration(proxyBeanMethods = false)
    static class RelojFijoConfig {
        @Bean
        @Primary
        Clock relojFijo() {
            return Clock.fixed(AHORA, ZoneOffset.UTC);
        }
    }

    @Autowired
    private MockMvc mockMvc;

    private record Base(Negocio negocio, Barbero leo, Servicio corte, Cliente juan, Cliente mario, SesionPrueba sesion) {
    }

    private Base preparar() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocio);
        Barbero leo = guardarBarbero(negocio, "Leo", true, 1);
        Barbero dani = guardarBarbero(negocio, "Dani", true, 2);
        guardarUsuarioBarbero(negocio, leo, "leo@brooklyn.pe", "Barbero2026!", true);
        Servicio corte = guardarServicio(negocio, "Corte clásico", "25.00", 30, 1, true);
        asignarDirecto(corte.getId(), leo.getId());
        asignarDirecto(corte.getId(), dani.getId());
        guardarHorarioSemanalDemo(negocio, leo, dani);
        Cliente juan = guardarCliente(negocio, "Juan P.", "900000001");
        Cliente mario = guardarCliente(negocio, "Mario S.", "900000002");
        SesionPrueba sesion = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");
        return new Base(negocio, leo, corte, juan, mario, sesion);
    }

    private long crearCita(Base b, Cliente cliente, String inicio) throws Exception {
        MvcResult r = ApiPruebaSoporte.postConSesion(mockMvc, "/api/admin/citas", """
                {"servicioId":%d,"barberoId":%d,"clienteId":%d,"inicio":"%s"}
                """.formatted(b.corte().getId(), b.leo().getId(), cliente.getId(), inicio), b.sesion());
        assertEquals(201, estado(r), cuerpo(r));
        return numero(r, "$.id");
    }

    private MvcResult reprogramar(Base b, long citaId, String inicio, Boolean forzar) throws Exception {
        String body = "{\"inicio\":\"" + inicio + "\"" + (forzar == null ? "" : ",\"forzarCruce\":" + forzar) + "}";
        return ApiPruebaSoporte.postConSesion(mockMvc, "/api/admin/citas/" + citaId + "/reprogramar", body, b.sesion());
    }

    @Test
    void reprogramarValidoConservaEstadoSnapshotsYAudita() throws Exception {
        Base b = preparar();
        long id = crearCita(b, b.juan(), "2026-12-21T16:00");

        MvcResult r = reprogramar(b, id, "2026-12-21T17:00", null);
        assertEquals(200, estado(r), cuerpo(r));
        assertEquals(id, numero(r, "$.id"));
        assertEquals("2026-12-21T17:00", ApiPruebaSoporte.json(r, "$.inicio"));
        assertEquals("2026-12-21T17:30", ApiPruebaSoporte.json(r, "$.fin"));
        assertEquals("CONFIRMADA", ApiPruebaSoporte.json(r, "$.estado"));
        assertEquals("ADMIN", ApiPruebaSoporte.json(r, "$.origen"));
        assertEquals("Corte clásico", ApiPruebaSoporte.json(r, "$.servicioNombre"));
        assertEquals(30, ((Number) ApiPruebaSoporte.jsonCrudo(r, "$.duracionMin")).intValue());
        assertEquals(25.0, ((Number) ApiPruebaSoporte.jsonCrudo(r, "$.precio")).doubleValue());
        assertEquals("2026-12-21 22:00:00", fechaHoraBd(id, "inicio"));
        assertEquals("2026-12-21 22:30:00", fechaHoraBd(id, "fin"));
        assertEquals(1, citaRepository.count());

        // Auditoría cita.reprogramar con inicio anterior y nuevo.
        var auditorias = auditoriaRepository.findByNegocioIdAndEntidadAndEntidadIdOrderByCreadoEnAscIdAsc(
                b.negocio().getId(), "cita", id);
        assertEquals(2, auditorias.size());
        assertEquals("cita.crear", auditorias.get(0).getAccion());
        assertEquals("cita.reprogramar", auditorias.get(1).getAccion());
        assertTrue(auditorias.get(1).getDatosJson().replaceAll("\\s+", "").contains("\"inicioAnterior\":\"2026-12-21T16:00\""));
        assertTrue(auditorias.get(1).getDatosJson().replaceAll("\\s+", "").contains("\"inicio\":\"2026-12-21T17:00\""));

        // Reprogramar a la misma hora: excluye la propia cita, no hay solape consigo misma.
        MvcResult mismaHora = reprogramar(b, id, "2026-12-21T17:00", null);
        assertEquals(200, estado(mismaHora), cuerpo(mismaHora));
        assertEquals("2026-12-21T17:00", ApiPruebaSoporte.json(mismaHora, "$.inicio"));

        // Cita PENDIENTE: se reprograma conservando el estado PENDIENTE.
        Cita pendiente = guardarCita(b.negocio(), b.mario(), b.leo(), b.corte(),
                LocalDateTime.of(2026, 12, 21, 18, 0), EstadoCita.PENDIENTE);
        MvcResult rPendiente = reprogramar(b, pendiente.getId(), "2026-12-21T18:30", null);
        assertEquals(200, estado(rPendiente), cuerpo(rPendiente));
        assertEquals("PENDIENTE", ApiPruebaSoporte.json(rPendiente, "$.estado"));
        assertEquals("2026-12-21T18:30", ApiPruebaSoporte.json(rPendiente, "$.inicio"));
        assertEquals("2026-12-21T19:00", ApiPruebaSoporte.json(rPendiente, "$.fin"));

        // A otro día y horario válido.
        MvcResult otroDia = reprogramar(b, id, "2026-12-22T10:00", null);
        assertEquals(200, estado(otroDia), cuerpo(otroDia));
        assertEquals("2026-12-22T10:00", ApiPruebaSoporte.json(otroDia, "$.inicio"));

        // Validaciones del body y cita inexistente/de otro negocio.
        MvcResult sinInicio = ApiPruebaSoporte.postConSesion(
                mockMvc, "/api/admin/citas/" + id + "/reprogramar", "{}", b.sesion());
        assertEquals(400, estado(sinInicio));
        assertEquals("Datos inválidos", ApiPruebaSoporte.json(sinInicio, "$.mensaje"));
        assertTrue(ApiPruebaSoporte.jsonCrudo(sinInicio, "$.errores.inicio") != null);
        MvcResult fechaMala = reprogramar(b, id, "22/12/2026 10:00", null);
        assertEquals(400, estado(fechaMala));
        assertEquals("Solicitud inválida", ApiPruebaSoporte.json(fechaMala, "$.mensaje"));
        MvcResult inexistente = reprogramar(b, 999999L, "2026-12-22T10:00", null);
        assertEquals(404, estado(inexistente));
        assertEquals("Cita no encontrada", ApiPruebaSoporte.json(inexistente, "$.mensaje"));
    }

    @Test
    void reprogramarValidaHorarioBloqueosYSolapeConAviso() throws Exception {
        Base b = preparar();
        long idA = crearCita(b, b.juan(), "2026-12-21T16:00");
        long idB = crearCita(b, b.mario(), "2026-12-21T17:00");

        // A → 17:15 cruza B (CONFIRMADA sin aviso): 409 CRUCE_NO_PERMITIDO, también forzando.
        for (Boolean forzar : new Boolean[] {null, Boolean.TRUE}) {
            MvcResult r = reprogramar(b, idA, "2026-12-21T17:15", forzar);
            assertEquals(409, estado(r), cuerpo(r));
            assertEquals("CRUCE_NO_PERMITIDO", ApiPruebaSoporte.json(r, "$.codigo"));
            assertEquals(idB, ((Number) ApiPruebaSoporte.jsonCrudo(r, "$.cruces[0].citaId")).longValue());
            assertEquals("Mario S.", ApiPruebaSoporte.json(r, "$.cruces[0].clienteNombre"));
            assertEquals("2026-12-21T17:00", ApiPruebaSoporte.json(r, "$.cruces[0].inicio"));
            assertEquals("2026-12-21T17:30", ApiPruebaSoporte.json(r, "$.cruces[0].fin"));
        }
        // A sigue en 16:00.
        assertEquals("2026-12-21T16:00", ApiPruebaSoporte.json(
                mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/api/admin/agenda").param("fecha", "2026-12-21").session(b.sesion().sesion())).andReturn(),
                "$.citas[0].inicio"));

        // B con aviso "aún no llega": A → 17:15 sin forzar da CRUCE_AUN_NO_LLEGA; con forzar se mueve.
        assertEquals(200, estado(ApiPruebaSoporte.postConSesion(
                mockMvc, "/api/admin/citas/" + idB + "/aviso-no-llega", null, b.sesion())));
        MvcResult aviso = reprogramar(b, idA, "2026-12-21T17:15", null);
        assertEquals(409, estado(aviso), cuerpo(aviso));
        assertEquals("CRUCE_AUN_NO_LLEGA", ApiPruebaSoporte.json(aviso, "$.codigo"));
        assertEquals(idB, ((Number) ApiPruebaSoporte.jsonCrudo(aviso, "$.cruces[0].citaId")).longValue());
        assertEquals("2026-12-21 21:00:00", fechaHoraBd(idA, "inicio"));

        MvcResult forzado = reprogramar(b, idA, "2026-12-21T17:15", true);
        assertEquals(200, estado(forzado), cuerpo(forzado));
        assertEquals("2026-12-21T17:15", ApiPruebaSoporte.json(forzado, "$.inicio"));
        assertEquals("2026-12-21T17:45", ApiPruebaSoporte.json(forzado, "$.fin"));
        assertEquals("CONFIRMADA", ApiPruebaSoporte.json(forzado, "$.estado"));
        assertEquals("2026-12-21 22:15:00", fechaHoraBd(idA, "inicio"));

        // Pasado → 400; fuera de horario → 400; bloqueo → 400.
        MvcResult pasado = reprogramar(b, idA, "2026-12-21T10:00", null);
        assertEquals(400, estado(pasado));
        assertEquals("La cita debe iniciar en el futuro", ApiPruebaSoporte.json(pasado, "$.mensaje"));
        MvcResult fuera = reprogramar(b, idA, "2026-12-21T21:00", null);
        assertEquals(400, estado(fuera));
        assertTrue(ApiPruebaSoporte.json(fuera, "$.mensaje").contains("fuera del horario"));
        bloqueoRepository.save(new Bloqueo(
                b.negocio(), b.leo(),
                TiempoNegocio.aUtc(LocalDateTime.of(2026, 12, 21, 19, 0), LIMA),
                TiempoNegocio.aUtc(LocalDateTime.of(2026, 12, 21, 20, 0), LIMA),
                "Cita médica"));
        MvcResult bloqueado = reprogramar(b, idA, "2026-12-21T19:00", null);
        assertEquals(400, estado(bloqueado));
        assertEquals("La cita se superpone con un bloqueo de la agenda", ApiPruebaSoporte.json(bloqueado, "$.mensaje"));
        // Nada de lo rechazado movió la cita.
        assertEquals("2026-12-21T17:15", fechaHoraLocalBd(idA, "inicio"));
    }

    @Test
    void reprogramarRechazaEstadosFinalesOEnAtencion() throws Exception {
        Base b = preparar();
        long id = crearCita(b, b.juan(), "2026-12-21T16:00");

        // EN_ATENCION → 409 y no cambia nada.
        assertEquals(200, estado(ApiPruebaSoporte.postConSesion(
                mockMvc, "/api/admin/citas/" + id + "/atender", null, b.sesion())));
        MvcResult enAtencion = reprogramar(b, id, "2026-12-21T17:00", true);
        assertEquals(409, estado(enAtencion), cuerpo(enAtencion));
        assertTrue(ApiPruebaSoporte.json(enAtencion, "$.mensaje").contains("EN_ATENCION"), cuerpo(enAtencion));
        assertTrue(!cuerpo(enAtencion).contains("\"codigo\""));
        assertEquals("2026-12-21 21:00:00", fechaHoraBd(id, "inicio"));
        assertEquals("EN_ATENCION", citaRepository.findById(id).orElseThrow().getEstado().name());

        // COMPLETADA → 409.
        assertEquals(200, estado(ApiPruebaSoporte.postConSesion(
                mockMvc, "/api/admin/citas/" + id + "/finalizar", null, b.sesion())));
        MvcResult completada = reprogramar(b, id, "2026-12-21T17:00", false);
        assertEquals(409, estado(completada), cuerpo(completada));
        assertTrue(ApiPruebaSoporte.json(completada, "$.mensaje").contains("COMPLETADA"));

        // CANCELADA → 409.
        long idCancelada = crearCita(b, b.mario(), "2026-12-21T18:00");
        assertEquals(200, estado(ApiPruebaSoporte.postConSesion(
                mockMvc, "/api/admin/citas/" + idCancelada + "/cancelar", "{}", b.sesion())));
        MvcResult cancelada = reprogramar(b, idCancelada, "2026-12-21T18:30", false);
        assertEquals(409, estado(cancelada), cuerpo(cancelada));
        assertTrue(ApiPruebaSoporte.json(cancelada, "$.mensaje").contains("CANCELADA"));

        // NO_ASISTIO → 409.
        long idNoShow = crearCita(b, b.juan(), "2026-12-21T19:00");
        assertEquals(200, estado(ApiPruebaSoporte.postConSesion(
                mockMvc, "/api/admin/citas/" + idNoShow + "/no-asistio", null, b.sesion())));
        MvcResult noShow = reprogramar(b, idNoShow, "2026-12-21T19:30", false);
        assertEquals(409, estado(noShow), cuerpo(noShow));
        assertTrue(ApiPruebaSoporte.json(noShow, "$.mensaje").contains("NO_ASISTIO"));

        // Estados intactos y horas sin mover.
        assertEquals(EstadoCita.COMPLETADA, citaRepository.findById(id).orElseThrow().getEstado());
        assertEquals(EstadoCita.CANCELADA, citaRepository.findById(idCancelada).orElseThrow().getEstado());
        assertEquals(EstadoCita.NO_ASISTIO, citaRepository.findById(idNoShow).orElseThrow().getEstado());
        assertEquals("2026-12-21T19:00", fechaHoraLocalBd(idNoShow, "inicio"));
    }

    private String fechaHoraLocalBd(long id, String columna) {
        String utc = fechaHoraBd(id, columna);
        LocalDateTime local = TiempoNegocio.aLocal(
                Instant.parse(utc.replace(" ", "T") + "Z"), LIMA);
        return local.toLocalDate() + "T" + String.format("%02d:%02d", local.getHour(), local.getMinute());
    }

    private String fechaHoraBd(long id, String columna) {
        if (!"inicio".equals(columna) && !"fin".equals(columna)) {
            throw new IllegalArgumentException("columna no permitida");
        }
        return jdbcTemplate.queryForObject(
                "SELECT DATE_FORMAT(" + columna + ", '%Y-%m-%d %H:%i:%s') FROM cita WHERE id = ?",
                String.class,
                id);
    }

    private static long numero(MvcResult r, String ruta) throws Exception {
        return ((Number) ApiPruebaSoporte.jsonCrudo(r, ruta)).longValue();
    }

    private static int estado(MvcResult r) {
        return r.getResponse().getStatus();
    }

    private static String cuerpo(MvcResult r) throws Exception {
        return ApiPruebaSoporte.cuerpo(r);
    }
}
