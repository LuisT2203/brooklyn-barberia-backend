package pe.terandigital.barberia.cita;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import pe.terandigital.barberia.model.Auditoria;
import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.model.Servicio;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte.SesionPrueba;
import pe.terandigital.barberia.soporte.BaseIntegracionTest;
import pe.terandigital.barberia.soporte.MutableClock;
import pe.terandigital.barberia.model.RolUsuario;
import pe.terandigital.barberia.model.Usuario;

import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.model.EstadoCita;
/**
 * Acciones sobre citas: cadena Confirmar → Aviso "aún no llega" → Atender → Finalizar, No
 * asistió con contador en el cliente, Cancelar con motivo, Volver a espera, transiciones
 * inválidas 409, auditoría con usuario correcto y permisos del barbero (solo sus citas, sin
 * acceso al panel del dueño).
 */
@SpringBootTest
@AutoConfigureMockMvc
class AccionesCitaIntegracionTest extends BaseIntegracionTest {

    private static final Instant BASE = Instant.parse("2026-12-21T15:10:00Z"); // lunes 10:10 Lima
    private static final ZoneId LIMA = ZoneId.of("America/Lima");
    private static final String CITAS = "/api/admin/citas";

    @TestConfiguration(proxyBeanMethods = false)
    static class RelojConfig {
        @Bean
        @Primary
        MutableClock relojMutable() {
            return new MutableClock(BASE);
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MutableClock reloj;

    @BeforeEach
    void reiniciarReloj() {
        reloj.fijar(BASE);
    }

    private record Base(
            Negocio negocio,
            Usuario admin,
            Usuario usuarioLeo,
            Barbero leo,
            Barbero dani,
            Servicio corte,
            Cliente juan,
            Cliente mario,
            SesionPrueba sesion) {
    }

    private Base preparar() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        Usuario admin = guardarAdminDemo(negocio);
        Barbero leo = guardarBarbero(negocio, "Leo", true, 1);
        Barbero dani = guardarBarbero(negocio, "Dani", true, 2);
        Usuario usuarioLeo = guardarUsuarioBarbero(negocio, leo, "leo@brooklyn.pe", "Barbero2026!", true);
        Servicio corte = guardarServicio(negocio, "Corte clásico", "25.00", 30, 1, true);
        asignarDirecto(corte.getId(), leo.getId());
        asignarDirecto(corte.getId(), dani.getId());
        guardarHorarioSemanalDemo(negocio, leo, dani);
        Cliente juan = guardarCliente(negocio, "Juan P.", "900000001");
        Cliente mario = guardarCliente(negocio, "Mario S.", "900000002");
        SesionPrueba sesion = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");
        return new Base(negocio, admin, usuarioLeo, leo, dani, corte, juan, mario, sesion);
    }

    private long crearCita(Base b, Barbero barbero, Cliente cliente, String inicio) throws Exception {
        MvcResult r = ApiPruebaSoporte.postConSesion(mockMvc, CITAS, """
                {"servicioId":%d,"barberoId":%d,"clienteId":%d,"inicio":"%s"}
                """.formatted(b.corte().getId(), barbero.getId(), cliente.getId(), inicio), b.sesion());
        assertEquals(201, estado(r), cuerpo(r));
        return numero(r, "$.id");
    }

    private MvcResult accion(Base b, long id, String accion) throws Exception {
        return accion(b, id, accion, null);
    }

    private MvcResult accion(Base b, long id, String accion, String body) throws Exception {
        return ApiPruebaSoporte.postConSesion(mockMvc, CITAS + "/" + id + "/" + accion, body, b.sesion());
    }

    @Test
    void cadenaConfirmarAvisoAtenderFinalizarYTransicionesInvalidas() throws Exception {
        Base b = preparar();
        // Cita PENDIENTE (como quedaría una reserva pública aún sin confirmar).
        Cita pendiente = guardarCita(b.negocio(), b.mario(), b.leo(), b.corte(),
                LocalDateTime.of(2026, 12, 21, 10, 30), EstadoCita.PENDIENTE);
        long id = pendiente.getId();

        // Aviso "aún no llega" sobre PENDIENTE → 409.
        MvcResult avisoPendiente = accion(b, id, "aviso-no-llega");
        assertEquals(409, estado(avisoPendiente), cuerpo(avisoPendiente));
        assertTrue(ApiPruebaSoporte.json(avisoPendiente, "$.mensaje").contains("PENDIENTE"));
        assertEquals(200, estado(ApiPruebaSoporte.postConSesion(
                mockMvc, CITAS + "/" + id + "/confirmar", null, b.sesion())));
        assertEquals("CONFIRMADA", citaRepository.findById(id).orElseThrow().getEstado().name());

        // Confirmar de nuevo (ya CONFIRMADA) → 409.
        MvcResult confirmarOtraVez = accion(b, id, "confirmar");
        assertEquals(409, estado(confirmarOtraVez));
        assertTrue(ApiPruebaSoporte.json(confirmarOtraVez, "$.mensaje").contains("CONFIRMADA"));

        // Aún no llega: setea aviso, no cambia estado y se puede repetir refrescando la hora.
        MvcResult aviso1 = accion(b, id, "aviso-no-llega");
        assertEquals(200, estado(aviso1), cuerpo(aviso1));
        assertEquals("CONFIRMADA", ApiPruebaSoporte.json(aviso1, "$.estado"));
        assertEquals("2026-12-21T10:10", ApiPruebaSoporte.json(aviso1, "$.avisoNoLlegaEn"));
        reloj.avanzar(Duration.ofMinutes(5));
        MvcResult aviso2 = accion(b, id, "aviso-no-llega");
        assertEquals(200, estado(aviso2), cuerpo(aviso2));
        assertEquals("CONFIRMADA", ApiPruebaSoporte.json(aviso2, "$.estado"));
        assertEquals("2026-12-21T10:15", ApiPruebaSoporte.json(aviso2, "$.avisoNoLlegaEn"));

        // Atender desde PENDIENTE → 409; desde CONFIRMADA → EN_ATENCION con inicioAtencionEn.
        Cita otraPendiente = guardarCita(b.negocio(), b.mario(), b.leo(), b.corte(),
                LocalDateTime.of(2026, 12, 21, 11, 0), EstadoCita.PENDIENTE);
        assertEquals(409, estado(accion(b, otraPendiente.getId(), "atender")));
        assertEquals(409, estado(accion(b, otraPendiente.getId(), "finalizar")));

        MvcResult atender = accion(b, id, "atender");
        assertEquals(200, estado(atender), cuerpo(atender));
        assertEquals("EN_ATENCION", ApiPruebaSoporte.json(atender, "$.estado"));
        assertEquals("2026-12-21T10:15", ApiPruebaSoporte.json(atender, "$.inicioAtencionEn"));
        // El aviso queda como antecedente (CU-15 A1).
        assertEquals("2026-12-21T10:15", ApiPruebaSoporte.json(atender, "$.avisoNoLlegaEn"));
        assertEquals(409, estado(accion(b, id, "atender")));
        assertEquals(409, estado(accion(b, id, "aviso-no-llega")));
        assertEquals(409, estado(accion(b, id, "confirmar")));
        assertEquals(409, estado(accion(b, id, "cancelar", "{}")));
        assertEquals(409, estado(accion(b, id, "no-asistio")));

        // Finalizar desde EN_ATENCION → COMPLETADA con completadoEn.
        MvcResult finalizar = accion(b, id, "finalizar");
        assertEquals(200, estado(finalizar), cuerpo(finalizar));
        assertEquals("COMPLETADA", ApiPruebaSoporte.json(finalizar, "$.estado"));
        assertEquals("2026-12-21T10:15", ApiPruebaSoporte.json(finalizar, "$.completadoEn"));

        // Doble finalizar y cualquier acción sobre una cita COMPLETADA → 409.
        for (String accion : new String[] {"finalizar", "atender", "aviso-no-llega", "no-asistio", "confirmar", "volver-a-espera"}) {
            MvcResult r = accion(b, id, accion);
            assertEquals(409, estado(r), accion + " → " + cuerpo(r));
            assertEquals("No se puede", ApiPruebaSoporte.json(r, "$.mensaje").substring(0, 11));
        }
        MvcResult cancelarCompletada = accion(b, id, "cancelar", "{\"motivo\":\"tarde\"}");
        assertEquals(409, estado(cancelarCompletada));
        assertEquals("COMPLETADA", citaRepository.findById(id).orElseThrow().getEstado().name());

        // Auditoría en orden con el usuario admin.
        List<Auditoria> auditorias = auditoriaRepository
                .findByNegocioIdAndEntidadAndEntidadIdOrderByCreadoEnAscIdAsc(b.negocio().getId(), "cita", id);
        assertEquals(List.of("cita.confirmar", "cita.aviso_no_llega", "cita.aviso_no_llega", "cita.atender", "cita.finalizar"),
                auditorias.stream().map(Auditoria::getAccion).toList());
        for (Auditoria auditoria : auditorias) {
            assertEquals(b.admin().getId(), jdbcTemplate.queryForObject(
                    "SELECT usuario_id FROM auditoria WHERE id = ?", Long.class, auditoria.getId()));
            assertTrue(!auditoria.getDatosJson().toLowerCase().contains("contrasena"));
        }
        assertTrue(auditorias.get(3).getDatosJson().replaceAll("\\s+", "").contains("\"estadoAnterior\":\"CONFIRMADA\""));
        assertTrue(auditorias.get(3).getDatosJson().replaceAll("\\s+", "").contains("\"estado\":\"EN_ATENCION\""));
        assertTrue(auditorias.get(4).getDatosJson().replaceAll("\\s+", "").contains("\"estado\":\"COMPLETADA\""));
    }

    @Test
    void noAsistioIncrementaContadorYUltimoNoShowDelCliente() throws Exception {
        Base b = preparar();
        long id1 = crearCita(b, b.leo(), b.juan(), "2026-12-21T12:00");
        assertEquals(0, noShowTotal(b.juan().getId()));

        MvcResult r1 = accion(b, id1, "no-asistio");
        assertEquals(200, estado(r1), cuerpo(r1));
        assertEquals("NO_ASISTIO", ApiPruebaSoporte.json(r1, "$.estado"));
        assertEquals("2026-12-21T10:10", ApiPruebaSoporte.json(r1, "$.noShowEn"));
        assertEquals(1, noShowTotal(b.juan().getId()));
        assertEquals("2026-12-21 15:10:00", fechaHoraBdCliente(b.juan().getId(), "ultimo_no_show_en"));
        assertEquals("2026-12-21 15:10:00", fechaHoraBdCita(id1, "no_show_en"));

        // El detalle del cliente lo refleja.
        MvcResult detalle = ApiPruebaSoporte.getConSesion(mockMvc, "/api/admin/clientes/" + b.juan().getId(), b.sesion());
        assertEquals(200, estado(detalle));
        assertEquals(1, ((Number) ApiPruebaSoporte.jsonCrudo(detalle, "$.noShowTotal")).intValue());
        assertEquals("2026-12-21T10:10", ApiPruebaSoporte.json(detalle, "$.ultimoNoShowEn"));

        // Segunda inasistencia (otra cita, otro momento) suma y actualiza la fecha.
        reloj.avanzar(Duration.ofMinutes(30));
        long id2 = crearCita(b, b.leo(), b.juan(), "2026-12-21T13:00");
        MvcResult r2 = accion(b, id2, "no-asistio");
        assertEquals(200, estado(r2), cuerpo(r2));
        assertEquals(2, noShowTotal(b.juan().getId()));
        assertEquals("2026-12-21 15:40:00", fechaHoraBdCliente(b.juan().getId(), "ultimo_no_show_en"));
        assertEquals(0, noShowTotal(b.mario().getId()));

        // No asistió sobre EN_ATENCION o CANCELADA → 409; sobre CONFIRMADA con aviso → permitido.
        long id3 = crearCita(b, b.leo(), b.mario(), "2026-12-21T14:00");
        assertEquals(200, estado(accion(b, id3, "atender")));
        assertEquals(409, estado(accion(b, id3, "no-asistio")));
        assertEquals("EN_ATENCION", citaRepository.findById(id3).orElseThrow().getEstado().name());

        long id4 = crearCita(b, b.leo(), b.mario(), "2026-12-21T15:00");
        assertEquals(200, estado(accion(b, id4, "cancelar", "{}")));
        assertEquals(409, estado(accion(b, id4, "no-asistio")));

        long id5 = crearCita(b, b.leo(), b.mario(), "2026-12-21T16:00");
        assertEquals(200, estado(accion(b, id5, "aviso-no-llega")));
        MvcResult r5 = accion(b, id5, "no-asistio");
        assertEquals(200, estado(r5), cuerpo(r5));
        assertEquals("NO_ASISTIO", ApiPruebaSoporte.json(r5, "$.estado"));
        assertEquals(1, noShowTotal(b.mario().getId()));

        List<Auditoria> noShows = auditoriaRepository
                .findByNegocioIdAndEntidadAndEntidadIdOrderByCreadoEnAscIdAsc(b.negocio().getId(), "cita", id1);
        assertEquals("cita.no_asistio", noShows.get(noShows.size() - 1).getAccion());
        assertTrue(noShows.get(noShows.size() - 1).getDatosJson().replaceAll("\\s+", "").contains("\"noShowTotal\":1"));
    }

    @Test
    void cancelarConMotivoOpcionalYVolverAEspera() throws Exception {
        Base b = preparar();
        long id1 = crearCita(b, b.leo(), b.juan(), "2026-12-21T12:00");
        MvcResult cancelada = accion(b, id1, "cancelar", "{\"motivo\":\"  Cliente avisó  \"}");
        assertEquals(200, estado(cancelada), cuerpo(cancelada));
        assertEquals("CANCELADA", ApiPruebaSoporte.json(cancelada, "$.estado"));
        assertEquals("Cliente avisó", ApiPruebaSoporte.json(cancelada, "$.motivoCancelacion"));
        assertEquals("2026-12-21T10:10", ApiPruebaSoporte.json(cancelada, "$.canceladaEn"));
        assertEquals(409, estado(accion(b, id1, "cancelar", "{}")));

        // Motivo vacío o ausente → null; body completamente ausente también es válido.
        long id2 = crearCita(b, b.leo(), b.juan(), "2026-12-21T13:00");
        MvcResult sinMotivo = accion(b, id2, "cancelar", "{\"motivo\":\"   \"}");
        assertEquals(200, estado(sinMotivo), cuerpo(sinMotivo));
        assertNull(ApiPruebaSoporte.jsonCrudo(sinMotivo, "$.motivoCancelacion"));

        long id3 = crearCita(b, b.leo(), b.juan(), "2026-12-21T14:00");
        MockHttpServletRequestBuilder sinBody = post(CITAS + "/" + id3 + "/cancelar").session(b.sesion().sesion());
        MvcResult rSinBody = mockMvc.perform(ApiPruebaSoporte.conCsrf(sinBody, b.sesion().csrf())).andReturn();
        assertEquals(200, estado(rSinBody), cuerpo(rSinBody));
        assertEquals("CANCELADA", ApiPruebaSoporte.json(rSinBody, "$.estado"));
        assertNull(ApiPruebaSoporte.jsonCrudo(rSinBody, "$.motivoCancelacion"));

        // Motivo demasiado largo → 400 con errores.motivo y la cita sigue activa.
        long id4 = crearCita(b, b.leo(), b.juan(), "2026-12-21T15:00");
        MvcResult motivoLargo = accion(b, id4, "cancelar", "{\"motivo\":\"" + "x".repeat(201) + "\"}");
        assertEquals(400, estado(motivoLargo), cuerpo(motivoLargo));
        assertEquals("Datos inválidos", ApiPruebaSoporte.json(motivoLargo, "$.mensaje"));
        assertTrue(ApiPruebaSoporte.jsonCrudo(motivoLargo, "$.errores.motivo") != null);
        assertEquals("CONFIRMADA", citaRepository.findById(id4).orElseThrow().getEstado().name());

        // PENDIENTE también se puede cancelar.
        Cita pendiente = guardarCita(b.negocio(), b.mario(), b.leo(), b.corte(),
                LocalDateTime.of(2026, 12, 21, 15, 30), EstadoCita.PENDIENTE);
        MvcResult cancelarPendiente = accion(b, pendiente.getId(), "cancelar", "{}");
        assertEquals(200, estado(cancelarPendiente), cuerpo(cancelarPendiente));
        assertEquals("CANCELADA", ApiPruebaSoporte.json(cancelarPendiente, "$.estado"));

        // Auditoría de cancelación con motivo.
        List<Auditoria> auditoriasCancelar = auditoriaRepository
                .findByNegocioIdAndEntidadAndEntidadIdOrderByCreadoEnAscIdAsc(b.negocio().getId(), "cita", id1);
        Auditoria cancelar = auditoriasCancelar.get(auditoriasCancelar.size() - 1);
        assertEquals("cita.cancelar", cancelar.getAccion());
        assertTrue(cancelar.getDatosJson().contains("Cliente avisó"));
        assertEquals(b.admin().getId(), jdbcTemplate.queryForObject(
                "SELECT usuario_id FROM auditoria WHERE id = ?", Long.class, cancelar.getId()));

        // Volver a espera: solo desde EN_ATENCION → CONFIRMADA y limpia inicioAtencionEn.
        long id5 = crearCita(b, b.leo(), b.mario(), "2026-12-21T16:00");
        assertEquals(409, estado(accion(b, id5, "volver-a-espera")));
        MvcResult atencion = accion(b, id5, "atender");
        assertEquals(200, estado(atencion), cuerpo(atencion));
        assertEquals("2026-12-21T10:10", ApiPruebaSoporte.json(atencion, "$.inicioAtencionEn"));
        reloj.avanzar(Duration.ofMinutes(3));
        MvcResult vuelta = accion(b, id5, "volver-a-espera");
        assertEquals(200, estado(vuelta), cuerpo(vuelta));
        assertEquals("CONFIRMADA", ApiPruebaSoporte.json(vuelta, "$.estado"));
        assertNull(ApiPruebaSoporte.jsonCrudo(vuelta, "$.inicioAtencionEn"));
        assertNull(fechaHoraBdCita(id5, "inicio_atencion_en"));
        assertEquals(409, estado(accion(b, id5, "volver-a-espera")));
        // Se puede volver a atender (corrección admin).
        MvcResult reatender = accion(b, id5, "atender");
        assertEquals(200, estado(reatender), cuerpo(reatender));
        assertEquals("EN_ATENCION", ApiPruebaSoporte.json(reatender, "$.estado"));
        assertEquals("2026-12-21T10:13", ApiPruebaSoporte.json(reatender, "$.inicioAtencionEn"));

        Auditoria volver = auditoriaRepository
                .findByNegocioIdAndEntidadAndEntidadIdOrderByCreadoEnAscIdAsc(b.negocio().getId(), "cita", id5)
                .stream().filter(a -> a.getAccion().equals("cita.volver_a_espera")).findFirst().orElseThrow();
        assertTrue(volver.getDatosJson().replaceAll("\\s+", "").contains("\"estadoAnterior\":\"EN_ATENCION\""));
        assertTrue(volver.getDatosJson().replaceAll("\\s+", "").contains("\"estado\":\"CONFIRMADA\""));
    }

    @Test
    void barberoOperaSoloSusCitasYNoAccedeAlPanelAdmin() throws Exception {
        Base b = preparar();
        long idLeo1 = crearCita(b, b.leo(), b.juan(), "2026-12-21T12:00");
        long idLeo2 = crearCita(b, b.leo(), b.juan(), "2026-12-21T13:00");
        long idLeo3 = crearCita(b, b.leo(), b.mario(), "2026-12-21T14:00");
        long idLeo4 = crearCita(b, b.leo(), b.mario(), "2026-12-21T15:00");
        long idDani = crearCita(b, b.dani(), b.mario(), "2026-12-21T12:00");

        // Cita en otro negocio para probar que el barbero no la ve ni la opera (404).
        Negocio negocioB = guardarNegocio("otra", "Otra Barbería");
        Barbero ajeno = guardarBarbero(negocioB, "Ajeno", true, 1);
        Servicio servicioB = guardarServicio(negocioB, "Corte B", "20.00", 30, 1, true);
        Cliente clienteB = guardarCliente(negocioB, "Cliente B", "900000003");
        Cita citaAjena = guardarCita(negocioB, clienteB, ajeno, servicioB,
                LocalDateTime.of(2026, 12, 21, 12, 0), EstadoCita.CONFIRMADA);

        SesionPrueba sesionLeo = ApiPruebaSoporte.iniciarSesion(mockMvc, "leo@brooklyn.pe", "Barbero2026!");

        // Agenda: solo sus 4 citas, sin teléfono.
        mockMvc.perform(get("/api/barbero/agenda").param("fecha", "2026-12-21").session(sesionLeo.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.citas", hasSize(4)))
                .andExpect(jsonPath("$.citas[0].cliente.telefono").doesNotExist());

        // Aún no llega → Atender → Finalizar sobre su cita (auditado con su usuario).
        MvcResult aviso = ApiPruebaSoporte.postConSesion(
                mockMvc, "/api/barbero/citas/" + idLeo1 + "/aviso-no-llega", null, sesionLeo);
        assertEquals(200, estado(aviso), cuerpo(aviso));
        assertEquals("CONFIRMADA", ApiPruebaSoporte.json(aviso, "$.estado"));
        assertEquals("2026-12-21T10:10", ApiPruebaSoporte.json(aviso, "$.avisoNoLlegaEn"));
        assertTrue(!cuerpo(aviso).contains("\"telefono\""));

        MvcResult atender = ApiPruebaSoporte.postConSesion(
                mockMvc, "/api/barbero/citas/" + idLeo1 + "/atender", null, sesionLeo);
        assertEquals(200, estado(atender), cuerpo(atender));
        assertEquals("EN_ATENCION", ApiPruebaSoporte.json(atender, "$.estado"));
        assertEquals("2026-12-21T10:10", ApiPruebaSoporte.json(atender, "$.inicioAtencionEn"));

        MvcResult finalizar = ApiPruebaSoporte.postConSesion(
                mockMvc, "/api/barbero/citas/" + idLeo1 + "/finalizar", null, sesionLeo);
        assertEquals(200, estado(finalizar), cuerpo(finalizar));
        assertEquals("COMPLETADA", ApiPruebaSoporte.json(finalizar, "$.estado"));
        assertEquals("2026-12-21T10:10", ApiPruebaSoporte.json(finalizar, "$.completadoEn"));

        List<Auditoria> auditorias = auditoriaRepository
                .findByNegocioIdAndEntidadAndEntidadIdOrderByCreadoEnAscIdAsc(b.negocio().getId(), "cita", idLeo1);
        assertEquals(List.of("cita.crear", "cita.aviso_no_llega", "cita.atender", "cita.finalizar"),
                auditorias.stream().map(Auditoria::getAccion).toList());
        for (int i = 1; i < auditorias.size(); i++) {
            assertEquals(b.usuarioLeo().getId(), jdbcTemplate.queryForObject(
                    "SELECT usuario_id FROM auditoria WHERE id = ?", Long.class, auditorias.get(i).getId()));
        }

        // No asistió sobre su cita CONFIRMADA → incrementa el contador del cliente.
        MvcResult noAsistio = ApiPruebaSoporte.postConSesion(
                mockMvc, "/api/barbero/citas/" + idLeo2 + "/no-asistio", null, sesionLeo);
        assertEquals(200, estado(noAsistio), cuerpo(noAsistio));
        assertEquals("NO_ASISTIO", ApiPruebaSoporte.json(noAsistio, "$.estado"));
        assertEquals(1, noShowTotal(b.juan().getId()));

        // Transición inválida para el barbero → 409.
        assertEquals(409, estado(ApiPruebaSoporte.postConSesion(
                mockMvc, "/api/barbero/citas/" + idLeo3 + "/finalizar", null, sesionLeo)));
        assertEquals(200, estado(ApiPruebaSoporte.postConSesion(
                mockMvc, "/api/barbero/citas/" + idLeo3 + "/atender", null, sesionLeo)));
        assertEquals(409, estado(ApiPruebaSoporte.postConSesion(
                mockMvc, "/api/barbero/citas/" + idLeo3 + "/no-asistio", null, sesionLeo)));
        assertEquals(409, estado(ApiPruebaSoporte.postConSesion(
                mockMvc, "/api/barbero/citas/" + idLeo3 + "/aviso-no-llega", null, sesionLeo)));

        // Cita de Dani o de otro negocio → 404 sin revelar existencia y sin tocar la cita
        // (confirmar incluido: el barbero solo confirma sus propias citas PENDIENTE).
        for (String accion : new String[] {"confirmar", "aviso-no-llega", "atender", "finalizar", "no-asistio"}) {
            MvcResult r = ApiPruebaSoporte.postConSesion(
                    mockMvc, "/api/barbero/citas/" + idDani + "/" + accion, null, sesionLeo);
            assertEquals(404, estado(r), accion + " → " + cuerpo(r));
            assertEquals("Cita no encontrada", ApiPruebaSoporte.json(r, "$.mensaje"));
        }
        assertEquals(404, estado(ApiPruebaSoporte.postConSesion(
                mockMvc, "/api/barbero/citas/" + citaAjena.getId() + "/atender", null, sesionLeo)));
        Cita citaDaniBd = citaRepository.findById(idDani).orElseThrow();
        assertEquals(EstadoCita.CONFIRMADA, citaDaniBd.getEstado());
        assertNull(citaDaniBd.getAvisoNoLlegaEn());
        assertEquals(EstadoCita.CONFIRMADA, citaRepository.findById(citaAjena.getId()).orElseThrow().getEstado());

        // El barbero no puede llamar a ningún endpoint de administración → 403.
        mockMvc.perform(get("/api/admin/agenda").session(sesionLeo.sesion()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/disponibilidad")
                        .param("fecha", "2026-12-21")
                        .param("servicioId", b.corte().getId().toString())
                        .param("barberoId", b.leo().getId().toString())
                        .session(sesionLeo.sesion()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/clientes").session(sesionLeo.sesion()))
                .andExpect(status().isForbidden());
        MvcResult crearComoBarbero = ApiPruebaSoporte.postConSesion(mockMvc, CITAS, """
                {"servicioId":%d,"barberoId":%d,"clienteId":%d,"inicio":"2026-12-21T18:00"}
                """.formatted(b.corte().getId(), b.leo().getId(), b.juan().getId()), sesionLeo);
        assertEquals(403, estado(crearComoBarbero));
        assertEquals("Acceso denegado", ApiPruebaSoporte.json(crearComoBarbero, "$.mensaje"));
        for (String accion : new String[] {"confirmar", "aviso-no-llega", "atender", "finalizar", "no-asistio", "cancelar", "volver-a-espera"}) {
            MvcResult r = ApiPruebaSoporte.postConSesion(mockMvc, CITAS + "/" + idLeo4 + "/" + accion, "{}", sesionLeo);
            assertEquals(403, estado(r), accion + " → " + cuerpo(r));
        }
        MvcResult reprogramarComoBarbero = ApiPruebaSoporte.postConSesion(mockMvc, CITAS + "/" + idLeo4 + "/reprogramar",
                "{\"inicio\":\"2026-12-21T19:00\"}", sesionLeo);
        assertEquals(403, estado(reprogramarComoBarbero));
        // La cita de Leo 4 sigue intacta tras los intentos.
        assertEquals("CONFIRMADA", citaRepository.findById(idLeo4).orElseThrow().getEstado().name());

        // Rutas de acciones que solo existen para el dueño no existen para el barbero → 404.
        for (String accion : new String[] {"cancelar", "reprogramar", "volver-a-espera"}) {
            MvcResult r = ApiPruebaSoporte.postConSesion(
                    mockMvc, "/api/barbero/citas/" + idLeo4 + "/" + accion, "{}", sesionLeo);
            assertEquals(404, estado(r), accion + " → " + cuerpo(r));
        }

        // El dueño no puede usar los endpoints de acción del barbero → 403.
        MvcResult duenoEnBarbero = ApiPruebaSoporte.postConSesion(
                mockMvc, "/api/barbero/citas/" + idLeo4 + "/atender", null, b.sesion());
        assertEquals(403, estado(duenoEnBarbero));
        assertEquals("Acceso denegado", ApiPruebaSoporte.json(duenoEnBarbero, "$.mensaje"));
        MvcResult duenoConfirmaComoBarbero = ApiPruebaSoporte.postConSesion(
                mockMvc, "/api/barbero/citas/" + idLeo4 + "/confirmar", null, b.sesion());
        assertEquals(403, estado(duenoConfirmaComoBarbero));

        // Sin sesión (con CSRF válido) → 401; sin CSRF → 403 antes de la sesión.
        Cookie csrf = ApiPruebaSoporte.obtenerCsrf(mockMvc);
        MvcResult sinSesion = mockMvc.perform(ApiPruebaSoporte.conCsrf(
                post("/api/barbero/citas/" + idLeo4 + "/atender").contentType(MediaType.APPLICATION_JSON), csrf)).andReturn();
        assertEquals(401, estado(sinSesion));
        assertEquals("No autenticado", ApiPruebaSoporte.json(sinSesion, "$.mensaje"));
        MvcResult sinCsrf = mockMvc.perform(post(CITAS + "/" + idLeo4 + "/confirmar").session(b.sesion().sesion())).andReturn();
        assertEquals(403, estado(sinCsrf));
        assertEquals("Token CSRF inválido o ausente", ApiPruebaSoporte.json(sinCsrf, "$.mensaje"));
    }

    private int noShowTotal(Long clienteId) {
        return jdbcTemplate.queryForObject("SELECT no_show_total FROM cliente WHERE id = ?", Integer.class, clienteId);
    }

    private String fechaHoraBdCliente(Long id, String columna) {
        if (!"ultimo_no_show_en".equals(columna) && !"bloqueado_en".equals(columna)) {
            throw new IllegalArgumentException("columna no permitida");
        }
        return jdbcTemplate.queryForObject(
                "SELECT DATE_FORMAT(" + columna + ", '%Y-%m-%d %H:%i:%s') FROM cliente WHERE id = ?", String.class, id);
    }

    private String fechaHoraBdCita(long id, String columna) {
        if (!"inicio_atencion_en".equals(columna) && !"no_show_en".equals(columna)) {
            throw new IllegalArgumentException("columna no permitida");
        }
        return jdbcTemplate.queryForObject(
                "SELECT DATE_FORMAT(" + columna + ", '%Y-%m-%d %H:%i:%s') FROM cita WHERE id = ?", String.class, id);
    }

    private static long numero(MvcResult r, String ruta) throws Exception {
        return ((Number) JsonPath.read(ApiPruebaSoporte.cuerpo(r), ruta)).longValue();
    }

    private static int estado(MvcResult r) {
        return r.getResponse().getStatus();
    }

    private static String cuerpo(MvcResult r) throws Exception {
        return ApiPruebaSoporte.cuerpo(r);
    }
}
