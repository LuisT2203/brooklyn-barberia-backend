package pe.terandigital.barberia.cita;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.model.Auditoria;
import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.model.Servicio;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte.SesionPrueba;
import pe.terandigital.barberia.soporte.BaseIntegracionTest;
import pe.terandigital.barberia.soporte.MutableClock;
import pe.terandigital.barberia.soporte.RelojMutableConfig;
import pe.terandigital.barberia.model.Usuario;

import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.model.EstadoCita;
import pe.terandigital.barberia.service.ExpiracionCitasService;
/**
 * Confirmación por el barbero de sus propias citas PENDIENTE
 * (POST /api/barbero/citas/{id}/confirmar): solo sus citas (ajena 404), solo PENDIENTE
 * (otro estado 409), pasa a CONFIRMADA y audita cita.confirmar con el usuario barbero en la
 * misma transacción. El dueño conserva su confirmación admin y no puede usar el endpoint del
 * barbero. Una reserva pública PENDIENTE confirmada por el barbero deja de expirar.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(RelojMutableConfig.class)
class ConfirmarBarberoIntegracionTest extends BaseIntegracionTest {

    private static final String BARBERO_CITAS = "/api/barbero/citas";
    private static final String ADMIN_CITAS = "/api/admin/citas";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MutableClock reloj;

    @Autowired
    private ExpiracionCitasService expiracionCitasService;

    private record Base(
            Negocio negocio,
            Usuario admin,
            Usuario usuarioLeo,
            Usuario usuarioDani,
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
        Usuario admin = guardarAdminDemo(negocio);
        Barbero leo = guardarBarbero(negocio, "Leo", true, 1);
        Barbero dani = guardarBarbero(negocio, "Dani", true, 2);
        Usuario usuarioLeo = guardarUsuarioBarbero(negocio, leo, "leo@brooklyn.pe", "Barbero2026!", true);
        Usuario usuarioDani = guardarUsuarioBarbero(negocio, dani, "dani@brooklyn.pe", "Barbero2026!", true);
        Servicio corte = guardarServicio(negocio, "Corte clásico", "25.00", 30, 1, true);
        asignarDirecto(corte.getId(), leo.getId());
        asignarDirecto(corte.getId(), dani.getId());
        guardarHorarioSemanalDemo(negocio, leo, dani);
        Cliente juan = guardarCliente(negocio, "Juan P.", "900000001");
        Cliente mario = guardarCliente(negocio, "Mario S.", "900000002");
        SesionPrueba sesionDueno = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");
        SesionPrueba sesionLeo = ApiPruebaSoporte.iniciarSesion(mockMvc, "leo@brooklyn.pe", "Barbero2026!");
        SesionPrueba sesionDani = ApiPruebaSoporte.iniciarSesion(mockMvc, "dani@brooklyn.pe", "Barbero2026!");
        return new Base(negocio, admin, usuarioLeo, usuarioDani, leo, dani, corte, juan, mario,
                sesionDueno, sesionLeo, sesionDani);
    }

    private Cita pendiente(Base b, Barbero barbero, Cliente cliente, LocalDateTime inicio) {
        return guardarCita(b.negocio(), cliente, barbero, b.corte(), inicio, EstadoCita.PENDIENTE);
    }

    private MvcResult confirmarBarbero(Base b, long citaId, SesionPrueba sesion) throws Exception {
        return ApiPruebaSoporte.postConSesion(
                mockMvc, BARBERO_CITAS + "/" + citaId + "/confirmar", null, sesion);
    }

    @Test
    void barberoConfirmaSuCitaPendienteConEstadoAuditoriaActorYSinTelefono() throws Exception {
        Base b = preparar();
        Cita cita = pendiente(b, b.leo(), b.juan(), LocalDateTime.of(2026, 12, 21, 12, 0));
        assertEquals(EstadoCita.PENDIENTE, cita.getEstado());

        MvcResult r = confirmarBarbero(b, cita.getId(), b.sesionLeo());
        assertEquals(200, ApiPruebaSoporte.estado(r), ApiPruebaSoporte.cuerpo(r));
        assertEquals("CONFIRMADA", ApiPruebaSoporte.json(r, "$.estado"));
        assertEquals("2026-12-21T12:00", ApiPruebaSoporte.json(r, "$.inicio"));
        assertEquals("2026-12-21T12:30", ApiPruebaSoporte.json(r, "$.fin"));
        assertFalse(ApiPruebaSoporte.cuerpo(r).contains("\"telefono\""),
                "la respuesta del barbero nunca incluye el teléfono del cliente");
        assertFalse(ApiPruebaSoporte.cuerpo(r).contains("+51900000001"));

        Cita enBd = citaRepository.findById(cita.getId()).orElseThrow();
        assertEquals(EstadoCita.CONFIRMADA, enBd.getEstado());
        assertNull(enBd.getInicioAtencionEn());
        assertNull(enBd.getCompletadoEn());

        List<Auditoria> auditorias = auditoriaRepository
                .findByNegocioIdAndEntidadAndEntidadIdOrderByCreadoEnAscIdAsc(
                        b.negocio().getId(), "cita", cita.getId());
        assertEquals(1, auditorias.size());
        Auditoria auditoria = auditorias.get(0);
        assertEquals("cita.confirmar", auditoria.getAccion());
        assertEquals(b.usuarioLeo().getId(), jdbcTemplate.queryForObject(
                "SELECT usuario_id FROM auditoria WHERE id = ?", Long.class, auditoria.getId()));
        String datos = auditoria.getDatosJson().replaceAll("\\s+", "");
        assertTrue(datos.contains("\"estadoAnterior\":\"PENDIENTE\""));
        assertTrue(datos.contains("\"estado\":\"CONFIRMADA\""));

        // Repetir sobre una cita ya CONFIRMADA → 409 y sin nueva auditoría.
        MvcResult repetir = confirmarBarbero(b, cita.getId(), b.sesionLeo());
        assertEquals(409, ApiPruebaSoporte.estado(repetir));
        assertTrue(ApiPruebaSoporte.json(repetir, "$.mensaje").contains("CONFIRMADA"));
        assertEquals(1, auditoriaRepository
                .findByNegocioIdAndEntidadAndEntidadIdOrderByCreadoEnAscIdAsc(
                        b.negocio().getId(), "cita", cita.getId()).size());
        assertEquals(EstadoCita.CONFIRMADA,
                citaRepository.findById(cita.getId()).orElseThrow().getEstado());
    }

    @Test
    void citaDeOtroBarberoOInexistenteDevuelve404SinCambios() throws Exception {
        Base b = preparar();
        Cita deDani = pendiente(b, b.dani(), b.juan(), LocalDateTime.of(2026, 12, 21, 12, 0));

        MvcResult ajena = confirmarBarbero(b, deDani.getId(), b.sesionLeo());
        assertEquals(404, ApiPruebaSoporte.estado(ajena), ApiPruebaSoporte.cuerpo(ajena));
        assertEquals("Cita no encontrada", ApiPruebaSoporte.json(ajena, "$.mensaje"));
        assertEquals(EstadoCita.PENDIENTE, citaRepository.findById(deDani.getId()).orElseThrow().getEstado());
        assertEquals(0, auditoriaRepository
                .findByNegocioIdAndEntidadAndEntidadIdOrderByCreadoEnAscIdAsc(
                        b.negocio().getId(), "cita", deDani.getId()).size());

        MvcResult inexistente = confirmarBarbero(b, 999999L, b.sesionLeo());
        assertEquals(404, ApiPruebaSoporte.estado(inexistente));
        assertEquals("Cita no encontrada", ApiPruebaSoporte.json(inexistente, "$.mensaje"));

        // La misma cita sí la puede confirmar su propio barbero (Dani).
        MvcResult propia = confirmarBarbero(b, deDani.getId(), b.sesionDani());
        assertEquals(200, ApiPruebaSoporte.estado(propia), ApiPruebaSoporte.cuerpo(propia));
        assertEquals("CONFIRMADA", ApiPruebaSoporte.json(propia, "$.estado"));
        assertEquals(b.usuarioDani().getId(), jdbcTemplate.queryForObject(
                "SELECT usuario_id FROM auditoria WHERE entidad = 'cita' AND entidad_id = ? AND accion = 'cita.confirmar'",
                Long.class, deDani.getId()));
    }

    @Test
    void estadosDistintosDePendienteDevuelven409YNoAlteranLaCita() throws Exception {
        Base b = preparar();
        LocalDateTime base = LocalDateTime.of(2026, 12, 21, 12, 0);
        long minuto = 0;
        for (EstadoCita estado : new EstadoCita[] {
                EstadoCita.CONFIRMADA, EstadoCita.EN_ATENCION, EstadoCita.COMPLETADA,
                EstadoCita.NO_ASISTIO, EstadoCita.CANCELADA, EstadoCita.EXPIRADA}) {
            Cita cita = guardarCita(b.negocio(), b.juan(), b.leo(), b.corte(),
                    base.plusMinutes(minuto), estado);
            minuto += 30;
            MvcResult r = confirmarBarbero(b, cita.getId(), b.sesionLeo());
            assertEquals(409, ApiPruebaSoporte.estado(r), estado + " → " + ApiPruebaSoporte.cuerpo(r));
            String mensaje = ApiPruebaSoporte.json(r, "$.mensaje");
            assertTrue(mensaje.contains("No se puede confirmar una cita en estado " + estado.name()),
                    "mensaje inesperado: " + mensaje);
            assertEquals(estado, citaRepository.findById(cita.getId()).orElseThrow().getEstado());
            assertEquals(0, auditoriaRepository
                    .findByNegocioIdAndEntidadAndEntidadIdOrderByCreadoEnAscIdAsc(
                            b.negocio().getId(), "cita", cita.getId()).size());
        }
    }

    @Test
    void dueñoConservaConfirmacionAdminPeroNoUsaEndpointBarbero() throws Exception {
        Base b = preparar();
        Cita cita = pendiente(b, b.leo(), b.juan(), LocalDateTime.of(2026, 12, 21, 12, 0));

        // El dueño no puede usar el endpoint del barbero → 403.
        MvcResult duenoEnBarbero = confirmarBarbero(b, cita.getId(), b.sesionDueno());
        assertEquals(403, ApiPruebaSoporte.estado(duenoEnBarbero));
        assertEquals("Acceso denegado", ApiPruebaSoporte.json(duenoEnBarbero, "$.mensaje"));
        assertEquals(EstadoCita.PENDIENTE, citaRepository.findById(cita.getId()).orElseThrow().getEstado());

        // El barbero no puede usar el endpoint admin de confirmar → 403.
        MvcResult barberoEnAdmin = ApiPruebaSoporte.postConSesion(
                mockMvc, ADMIN_CITAS + "/" + cita.getId() + "/confirmar", "{}", b.sesionLeo());
        assertEquals(403, ApiPruebaSoporte.estado(barberoEnAdmin));
        assertEquals("Acceso denegado", ApiPruebaSoporte.json(barberoEnAdmin, "$.mensaje"));

        // El dueño conserva su confirmación admin (200) y audita con su usuario.
        MvcResult duenoAdmin = ApiPruebaSoporte.postConSesion(
                mockMvc, ADMIN_CITAS + "/" + cita.getId() + "/confirmar", "{}", b.sesionDueno());
        assertEquals(200, ApiPruebaSoporte.estado(duenoAdmin), ApiPruebaSoporte.cuerpo(duenoAdmin));
        assertEquals("CONFIRMADA", ApiPruebaSoporte.json(duenoAdmin, "$.estado"));
        assertEquals(b.admin().getId(), jdbcTemplate.queryForObject(
                "SELECT usuario_id FROM auditoria WHERE entidad = 'cita' AND entidad_id = ? AND accion = 'cita.confirmar'",
                Long.class, cita.getId()));

        // Sin sesión (con CSRF) → 401; sin CSRF → 403.
        Cita otra = pendiente(b, b.leo(), b.mario(), LocalDateTime.of(2026, 12, 21, 14, 0));
        Cookie csrf = ApiPruebaSoporte.obtenerCsrf(mockMvc);
        MvcResult sinSesion = mockMvc.perform(ApiPruebaSoporte.conCsrf(
                post(BARBERO_CITAS + "/" + otra.getId() + "/confirmar")
                        .contentType(MediaType.APPLICATION_JSON), csrf)).andReturn();
        assertEquals(401, ApiPruebaSoporte.estado(sinSesion));
        assertEquals("No autenticado", ApiPruebaSoporte.json(sinSesion, "$.mensaje"));

        MvcResult sinCsrf = mockMvc.perform(post(BARBERO_CITAS + "/" + otra.getId() + "/confirmar")
                .session(b.sesionLeo().sesion())).andReturn();
        assertEquals(403, ApiPruebaSoporte.estado(sinCsrf));
        assertEquals("Token CSRF inválido o ausente", ApiPruebaSoporte.json(sinCsrf, "$.mensaje"));
        assertEquals(EstadoCita.PENDIENTE, citaRepository.findById(otra.getId()).orElseThrow().getEstado());
    }

    @Test
    void reservaPublicaPendienteConfirmadaPorBarberoDejaDeExpirar() throws Exception {
        Base b = preparar();
        MvcResult reserva = mockMvc.perform(post("/api/publico/b/brooklyn/citas")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"servicioId":%d,"barberoId":%d,"inicio":"2026-12-21T12:00",
                                 "nombre":"Ana Pérez","telefono":"987654321","aceptaDatos":true}
                                """.formatted(b.corte().getId(), b.leo().getId())))
                .andReturn();
        assertEquals(201, ApiPruebaSoporte.estado(reserva), ApiPruebaSoporte.cuerpo(reserva));
        String token = ApiPruebaSoporte.json(reserva, "$.gestionToken");
        long citaId = jdbcTemplate.queryForObject(
                "SELECT id FROM cita WHERE gestion_token = ?", Long.class, token);
        assertEquals("PENDIENTE", jdbcTemplate.queryForObject(
                "SELECT estado FROM cita WHERE id = ?", String.class, citaId));

        // Otra cita PENDIENTE de Dani (no la confirma nadie) sirve de control para el job.
        Cita control = pendiente(b, b.dani(), b.mario(), LocalDateTime.of(2026, 12, 21, 13, 0));
        control.setRetencionHasta(reloj.instant().plusSeconds(15 * 60L));
        citaRepository.saveAndFlush(control);

        // El barbero Leo confirma su propia reserva pública PENDIENTE (teléfono ya verificado;
        // el bloqueo por teléfono sin verificar se prueba en la suite de WhatsApp).
        Long clienteId = jdbcTemplate.queryForObject(
                "SELECT cliente_id FROM cita WHERE id = ?", Long.class, citaId);
        jdbcTemplate.update("UPDATE cliente SET telefono_verificado_en = ? WHERE id = ?",
                LocalDateTime.of(2026, 12, 21, 15, 10, 0), clienteId);

        MvcResult confirmada = confirmarBarbero(b, citaId, b.sesionLeo());
        assertEquals(200, ApiPruebaSoporte.estado(confirmada), ApiPruebaSoporte.cuerpo(confirmada));
        assertEquals("CONFIRMADA", ApiPruebaSoporte.json(confirmada, "$.estado"));
        assertEquals(b.usuarioLeo().getId(), jdbcTemplate.queryForObject(
                "SELECT usuario_id FROM auditoria WHERE entidad = 'cita' AND entidad_id = ? AND accion = 'cita.confirmar'",
                Long.class, citaId));

        // Pasan horas (la retención original vencía a las 10:25): la confirmada no expira; el
        // control PENDIENTE de Dani sí.
        reloj.avanzar(Duration.ofHours(3));
        assertEquals(1, expiracionCitasService.expirarVencidas());
        assertEquals("CONFIRMADA", jdbcTemplate.queryForObject(
                "SELECT estado FROM cita WHERE id = ?", String.class, citaId));
        assertEquals("EXPIRADA", jdbcTemplate.queryForObject(
                "SELECT estado FROM cita WHERE id = ?", String.class, control.getId()));

        // La vista pública por token refleja CONFIRMADA y ya no muestra retención.
        MvcResult publica = mockMvc.perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                                .get("/api/publico/citas/" + token))
                .andReturn();
        assertEquals(200, ApiPruebaSoporte.estado(publica));
        assertEquals("CONFIRMADA", ApiPruebaSoporte.json(publica, "$.estado"));
        assertFalse(ApiPruebaSoporte.cuerpo(publica).contains("retencionHasta"));
    }
}
