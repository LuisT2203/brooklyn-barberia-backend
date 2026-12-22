package pe.terandigital.barberia.cita;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.time.Instant;
import java.time.LocalDateTime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.model.EstadoCita;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.model.Servicio;
import pe.terandigital.barberia.model.Usuario;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte.SesionPrueba;
import pe.terandigital.barberia.soporte.BaseIntegracionTest;
import pe.terandigital.barberia.soporte.MutableClock;
import pe.terandigital.barberia.soporte.RelojMutableConfig;

/**
 * Avisos internos de reservas públicas pendientes: el dueño ve todas las PENDIENTE vigentes del
 * negocio; el barbero solo las de su propia agenda. Excluye vencidas, pasadas y no pendientes,
 * no expone teléfonos y respeta roles (401/403).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(RelojMutableConfig.class)
class ReservasPendientesIntegracionTest extends BaseIntegracionTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MutableClock reloj;

    private record Base(
            Negocio negocio,
            Barbero leo,
            Barbero dani,
            Servicio corte,
            Cliente juan,
            Cliente mario,
            SesionPrueba sesionDueno,
            SesionPrueba sesionLeo,
            SesionPrueba sesionDani) {
    }

    @BeforeEach
    void reiniciarReloj() {
        reloj.fijar(RelojMutableConfig.BASE);
    }

    private Base preparar() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocio);
        Barbero leo = guardarBarbero(negocio, "Leo", true, 1);
        Barbero dani = guardarBarbero(negocio, "Dani", true, 2);
        guardarUsuarioBarbero(negocio, leo, "leo@brooklyn.pe", "Barbero2026!", true);
        guardarUsuarioBarbero(negocio, dani, "dani@brooklyn.pe", "Barbero2026!", true);
        Servicio corte = guardarServicio(negocio, "Corte clásico", "25.00", 30, 1, true);
        guardarHorarioSemanalDemo(negocio, leo, dani);
        Cliente juan = guardarCliente(negocio, "Juan P.", "900000001");
        Cliente mario = guardarCliente(negocio, "Mario S.", "900000002");
        SesionPrueba dueno = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");
        SesionPrueba sesionLeo = ApiPruebaSoporte.iniciarSesion(mockMvc, "leo@brooklyn.pe", "Barbero2026!");
        SesionPrueba sesionDani = ApiPruebaSoporte.iniciarSesion(mockMvc, "dani@brooklyn.pe", "Barbero2026!");
        return new Base(negocio, leo, dani, corte, juan, mario, dueno, sesionLeo, sesionDani);
    }

    private void pendiente(
            Base b, Barbero barbero, Cliente cliente, LocalDateTime inicio, Instant retencion) {
        var cita = guardarCita(b.negocio(), cliente, barbero, b.corte(), inicio, EstadoCita.PENDIENTE);
        cita.setRetencionHasta(retencion);
        citaRepository.saveAndFlush(cita);
    }

    @Test
    void duenoVePendientesVigentesDeTodosLosBarberosSinTelefono() throws Exception {
        Base b = preparar();
        Instant base = RelojMutableConfig.BASE;
        pendiente(b, b.leo(), b.juan(), LocalDateTime.of(2026, 12, 21, 12, 0), base.plusSeconds(900));
        pendiente(b, b.dani(), b.mario(), LocalDateTime.of(2026, 12, 21, 12, 30), base.plusSeconds(900));

        // Vencida por retención, pasada y en otro estado: no deben aparecer como pendientes vigentes.
        pendiente(b, b.leo(), b.juan(), LocalDateTime.of(2026, 12, 21, 13, 0), base.minusSeconds(1));
        pendiente(b, b.leo(), b.juan(), LocalDateTime.of(2026, 12, 21, 9, 30), base.plusSeconds(900));
        var confirmada = guardarCita(
                b.negocio(), b.juan(), b.leo(), b.corte(),
                LocalDateTime.of(2026, 12, 21, 14, 0), EstadoCita.CONFIRMADA);
        confirmada.setRetencionHasta(base.plusSeconds(900));
        citaRepository.saveAndFlush(confirmada);

        MvcResult r = ApiPruebaSoporte.getConSesion(
                mockMvc, "/api/admin/citas/pendientes", b.sesionDueno());
        assertEquals(200, ApiPruebaSoporte.estado(r), ApiPruebaSoporte.cuerpo(r));
        Integer cantidad = ApiPruebaSoporte.jsonCrudo(r, "$.length()");
        assertEquals(2, cantidad);
        assertEquals("Juan P.", ApiPruebaSoporte.json(r, "$[0].clienteNombre"));
        assertEquals("2026-12-21T12:00", ApiPruebaSoporte.json(r, "$[0].inicio"));
        assertEquals("Leo", ApiPruebaSoporte.json(r, "$[0].barberoNombre"));
        assertEquals("Mario S.", ApiPruebaSoporte.json(r, "$[1].clienteNombre"));
        assertEquals("Dani", ApiPruebaSoporte.json(r, "$[1].barberoNombre"));

        String cuerpo = ApiPruebaSoporte.cuerpo(r);
        assertFalse(cuerpo.contains("900000001"), "no debe exponer teléfonos");
        assertFalse(cuerpo.contains("900000002"), "no debe exponer teléfonos");
    }

    @Test
    void barberoVeSoloSusPendientesYRespetaRoles() throws Exception {
        Base b = preparar();
        Instant base = RelojMutableConfig.BASE;
        pendiente(b, b.leo(), b.juan(), LocalDateTime.of(2026, 12, 21, 12, 0), base.plusSeconds(900));
        pendiente(b, b.dani(), b.mario(), LocalDateTime.of(2026, 12, 21, 12, 30), base.plusSeconds(900));

        MvcResult leo = ApiPruebaSoporte.getConSesion(
                mockMvc, "/api/barbero/citas/pendientes", b.sesionLeo());
        assertEquals(200, ApiPruebaSoporte.estado(leo));
        assertEquals(1, (Integer) ApiPruebaSoporte.jsonCrudo(leo, "$.length()"));
        assertEquals("Juan P.", ApiPruebaSoporte.json(leo, "$[0].clienteNombre"));
        assertFalse(ApiPruebaSoporte.cuerpo(leo).contains("Mario S."));
        assertFalse(ApiPruebaSoporte.cuerpo(leo).contains("900000001"));

        MvcResult dani = ApiPruebaSoporte.getConSesion(
                mockMvc, "/api/barbero/citas/pendientes", b.sesionDani());
        assertEquals(1, (Integer) ApiPruebaSoporte.jsonCrudo(dani, "$.length()"));
        assertEquals("Mario S.", ApiPruebaSoporte.json(dani, "$[0].clienteNombre"));

        assertEquals(403, ApiPruebaSoporte.estado(
                ApiPruebaSoporte.getConSesion(mockMvc, "/api/admin/citas/pendientes", b.sesionLeo())));
        assertEquals(403, ApiPruebaSoporte.estado(
                ApiPruebaSoporte.getConSesion(mockMvc, "/api/barbero/citas/pendientes", b.sesionDueno())));
        assertEquals(401, mockMvc.perform(get("/api/admin/citas/pendientes")).andReturn().getResponse().getStatus());
        assertEquals(401, mockMvc.perform(get("/api/barbero/citas/pendientes")).andReturn().getResponse().getStatus());
    }
}
