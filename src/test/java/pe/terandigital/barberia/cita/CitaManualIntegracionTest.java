package pe.terandigital.barberia.cita;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.jayway.jsonpath.JsonPath;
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
import pe.terandigital.barberia.model.HorarioBarbero;
import pe.terandigital.barberia.util.TiempoNegocio;
import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.model.Servicio;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte.SesionPrueba;
import pe.terandigital.barberia.soporte.BaseIntegracionTest;
import pe.terandigital.barberia.model.RolUsuario;
import pe.terandigital.barberia.model.Usuario;
import pe.terandigital.barberia.security.UsuarioPrincipal;

import pe.terandigital.barberia.dto.CitaDto;
import pe.terandigital.barberia.dto.CrearCitaRequest;
import pe.terandigital.barberia.exception.CruceCitaException;
import pe.terandigital.barberia.model.Auditoria;
import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.model.EstadoCita;
import pe.terandigital.barberia.service.CitaService;
/**
 * Creación manual de citas (CU-12, RN-14/RN-15): caso feliz con snapshots y auditoría,
 * validaciones de horario/bloqueos/estado, solapes con aviso "aún no llega" y forzarCruce,
 * estados terminales que no ocupan y concurrencia real con bloqueo de la fila del barbero.
 */
@SpringBootTest
@AutoConfigureMockMvc
class CitaManualIntegracionTest extends BaseIntegracionTest {

    /** Lunes 2026-12-21 10:10 en Lima (UTC-5). */
    private static final Instant AHORA = Instant.parse("2026-12-21T15:10:00Z");
    private static final ZoneId LIMA = ZoneId.of("America/Lima");
    private static final String CITAS = "/api/admin/citas";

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

    @Autowired
    private CitaService citaService;

    private record Base(
            Negocio negocio,
            Usuario admin,
            Barbero leo,
            Barbero dani,
            Barbero santi,
            Barbero inactivo,
            Servicio corte,
            Servicio combo,
            Servicio cejas,
            Servicio servicioInactivo,
            Cliente juan,
            Cliente mario,
            SesionPrueba sesion) {
    }

    private Base preparar() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        Usuario admin = guardarAdminDemo(negocio);
        Barbero leo = guardarBarbero(negocio, "Leo", true, 1);
        Barbero dani = guardarBarbero(negocio, "Dani", true, 2);
        Barbero santi = guardarBarbero(negocio, "Santi", true, 3);
        Barbero inactivo = guardarBarbero(negocio, "Inactivo", false, 4);
        guardarUsuarioBarbero(negocio, leo, "leo@brooklyn.pe", "Barbero2026!", true);

        Servicio corte = guardarServicio(negocio, "Corte clásico", "25.00", 30, 1, true);
        Servicio combo = guardarServicio(negocio, "Corte + barba", "40.00", 50, 2, true);
        Servicio cejas = guardarServicio(negocio, "Cejas", "10.00", 15, 3, true);
        Servicio servicioInactivo = guardarServicio(negocio, "Servicio viejo", "15.00", 20, 4, false);
        asignarDirecto(corte.getId(), leo.getId());
        asignarDirecto(corte.getId(), dani.getId());
        asignarDirecto(corte.getId(), inactivo.getId());
        asignarDirecto(combo.getId(), leo.getId());
        asignarDirecto(combo.getId(), santi.getId());
        asignarDirecto(cejas.getId(), leo.getId());
        asignarDirecto(servicioInactivo.getId(), leo.getId());
        guardarHorarioSemanalDemo(negocio, leo, dani, santi);

        Cliente juan = guardarCliente(negocio, "Juan P.", "900000001");
        Cliente mario = guardarCliente(negocio, "Mario S.", "900000002");

        Negocio negocioB = guardarNegocio("otra", "Otra Barbería");
        guardarAdmin(negocioB, "admin@otra.pe", "OtraClave2026!", "Admin B", RolUsuario.DUENO, true);
        guardarBarbero(negocioB, "Ajeno", true, 1);
        guardarServicio(negocioB, "Corte B", "20.00", 30, 1, true);
        guardarCliente(negocioB, "Cliente B", "900000003");

        SesionPrueba sesion = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");
        return new Base(negocio, admin, leo, dani, santi, inactivo, corte, combo, cejas, servicioInactivo,
                juan, mario, sesion);
    }

    private String body(Long servicioId, Long barberoId, Long clienteId, String inicio, Boolean forzarCruce) {
        return """
                {"servicioId":%d,"barberoId":%d,"clienteId":%d,"inicio":"%s"%s}
                """.formatted(
                servicioId,
                barberoId,
                clienteId,
                inicio,
                forzarCruce == null ? "" : ",\"forzarCruce\":" + forzarCruce);
    }

    private MvcResult crear(Base b, Long servicioId, Long barberoId, Long clienteId, String inicio, Boolean forzar) throws Exception {
        return ApiPruebaSoporte.postConSesion(mockMvc, CITAS,
                body(servicioId, barberoId, clienteId, inicio, forzar), b.sesion());
    }

    private void bloqueo(Base b, Barbero barbero, LocalDateTime inicio, LocalDateTime fin) {
        bloqueoRepository.save(new Bloqueo(
                b.negocio(),
                barbero,
                TiempoNegocio.aUtc(inicio, LIMA),
                TiempoNegocio.aUtc(fin, LIMA),
                "Bloqueo de prueba"));
    }

    @Test
    void crearCitaManualFelizConSnapshotsYAuditoria() throws Exception {
        Base b = preparar();

        MvcResult r = crear(b, b.corte().getId(), b.leo().getId(), b.juan().getId(), "2026-12-21T16:00", null);
        assertEquals(201, estado(r), cuerpo(r));
        long id = numero(r, "$.id");
        assertEquals("CONFIRMADA", ApiPruebaSoporte.json(r, "$.estado"));
        assertEquals("ADMIN", ApiPruebaSoporte.json(r, "$.origen"));
        assertEquals("Corte clásico", ApiPruebaSoporte.json(r, "$.servicioNombre"));
        assertEquals("Leo", ApiPruebaSoporte.json(r, "$.barberoNombre"));
        assertEquals("2026-12-21T16:00", ApiPruebaSoporte.json(r, "$.inicio"));
        assertEquals("2026-12-21T16:30", ApiPruebaSoporte.json(r, "$.fin"));
        assertEquals(25.0, ((Number) ApiPruebaSoporte.jsonCrudo(r, "$.precio")).doubleValue());
        assertEquals(30, ((Number) ApiPruebaSoporte.jsonCrudo(r, "$.duracionMin")).intValue());
        assertEquals(b.leo().getId(), ((Number) ApiPruebaSoporte.jsonCrudo(r, "$.barberoId")).longValue());
        assertEquals(b.corte().getId(), ((Number) ApiPruebaSoporte.jsonCrudo(r, "$.servicioId")).longValue());
        assertEquals(b.juan().getId(), ((Number) ApiPruebaSoporte.jsonCrudo(r, "$.cliente.id")).longValue());
        assertEquals("Juan P.", ApiPruebaSoporte.json(r, "$.cliente.nombre"));
        assertEquals("+51900000001", ApiPruebaSoporte.json(r, "$.cliente.telefono"));
        assertEquals("2026-12-21T10:10", ApiPruebaSoporte.json(r, "$.creadoEn"));
        assertNull(ApiPruebaSoporte.jsonCrudo(r, "$.avisoNoLlegaEn"));
        assertNull(ApiPruebaSoporte.jsonCrudo(r, "$.inicioAtencionEn"));
        assertNull(ApiPruebaSoporte.jsonCrudo(r, "$.completadoEn"));
        assertNull(ApiPruebaSoporte.jsonCrudo(r, "$.noShowEn"));
        assertNull(ApiPruebaSoporte.jsonCrudo(r, "$.canceladaEn"));
        assertNull(ApiPruebaSoporte.jsonCrudo(r, "$.motivoCancelacion"));

        // En la base se guardan UTC y los snapshots del servicio (RN-11).
        assertEquals("2026-12-21 21:00:00", fechaHoraBd(id, "inicio"));
        assertEquals("2026-12-21 21:30:00", fechaHoraBd(id, "fin"));
        assertEquals("CONFIRMADA", jdbcTemplate.queryForObject("SELECT estado FROM cita WHERE id = ?", String.class, id));
        assertEquals("ADMIN", jdbcTemplate.queryForObject("SELECT origen FROM cita WHERE id = ?", String.class, id));
        assertEquals("Corte clásico", jdbcTemplate.queryForObject("SELECT servicio_nombre FROM cita WHERE id = ?", String.class, id));
        assertEquals("25.00", jdbcTemplate.queryForObject("SELECT CAST(precio AS CHAR) FROM cita WHERE id = ?", String.class, id));
        assertEquals(30, jdbcTemplate.queryForObject("SELECT duracion_min FROM cita WHERE id = ?", Integer.class, id));

        // Inicio exactamente igual a "ahora" local (10:10) se acepta y no exige grilla.
        MvcResult ahoraMismo = crear(b, b.corte().getId(), b.leo().getId(), b.mario().getId(), "2026-12-21T10:10", null);
        assertEquals(201, estado(ahoraMismo), cuerpo(ahoraMismo));
        assertEquals("2026-12-21T10:10", ApiPruebaSoporte.json(ahoraMismo, "$.inicio"));
        assertEquals("2026-12-21T10:40", ApiPruebaSoporte.json(ahoraMismo, "$.fin"));

        // Inicio en el pasado → 400.
        MvcResult pasado = crear(b, b.corte().getId(), b.leo().getId(), b.juan().getId(), "2026-12-21T10:00", null);
        assertEquals(400, estado(pasado), cuerpo(pasado));
        assertEquals("La cita debe iniciar en el futuro", ApiPruebaSoporte.json(pasado, "$.mensaje"));

        // Editar el servicio no altera la cita: snapshots inmutables.
        jdbcTemplate.update("UPDATE servicio SET nombre = 'Corte premium', precio = 99.00, duracion_min = 45 WHERE id = ?",
                b.corte().getId());
        MvcResult agenda = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/api/admin/agenda").param("fecha", "2026-12-21").session(b.sesion().sesion()))
                .andReturn();
        assertEquals(200, estado(agenda));
        String bodyAgenda = cuerpo(agenda);
        assertTrue(bodyAgenda.contains("\"servicioNombre\":\"Corte clásico\""), bodyAgenda);
        assertTrue(bodyAgenda.contains("\"duracionMin\":30"), bodyAgenda);
        assertTrue(!bodyAgenda.contains("Corte premium"), bodyAgenda);

        // Auditoría cita.crear en la misma transacción, con usuario admin y sin datos sensibles.
        List<pe.terandigital.barberia.model.Auditoria> auditorias = auditoriaRepository
                .findByNegocioIdAndEntidadAndEntidadIdOrderByCreadoEnAscIdAsc(b.negocio().getId(), "cita", id);
        assertEquals(1, auditorias.size());
        assertEquals("cita.crear", auditorias.get(0).getAccion());
        assertEquals(b.admin().getId(), jdbcTemplate.queryForObject(
                "SELECT usuario_id FROM auditoria WHERE id = ?", Long.class, auditorias.get(0).getId()));
        assertTrue(auditorias.get(0).getDatosJson().replaceAll("\\s+", "").contains("\"citaId\":" + id));
        assertTrue(auditorias.get(0).getDatosJson().replaceAll("\\s+", "").contains("\"estado\":\"CONFIRMADA\""));
        assertTrue(!auditorias.get(0).getDatosJson().toLowerCase().contains("contrasena"));
    }

    @Test
    void rechazaFueraDeHorarioBloqueosServicioOBarberoInactivoYNoHabilitado() throws Exception {
        Base b = preparar();

        // --- Fuera del horario del negocio (Lun–Sáb 10–21, Dom 10–15).
        for (String inicio : new String[] {
                "2026-12-22T09:30", "2026-12-21T21:00", "2026-12-21T20:40", "2026-12-27T14:45"}) {
            MvcResult r = crear(b, b.corte().getId(), b.leo().getId(), b.juan().getId(), inicio, null);
            assertEquals(400, estado(r), inicio + " → " + cuerpo(r));
            assertTrue(ApiPruebaSoporte.json(r, "$.mensaje").contains("fuera del horario"), cuerpo(r));
        }
        // Domingo 14:30 + 30 min = 15:00 exacto: sí entra.
        MvcResult domingoOk = crear(b, b.corte().getId(), b.leo().getId(), b.juan().getId(), "2026-12-27T14:30", null);
        assertEquals(201, estado(domingoOk), cuerpo(domingoOk));

        // --- Horario del barbero más estrecho: Santi solo lunes 15:00–20:00.
        jdbcTemplate.update("DELETE FROM horario_barbero WHERE barbero_id = ?", b.santi().getId());
        horarioBarberoRepository.save(new HorarioBarbero(
                b.negocio(), b.santi(), 1, LocalTime.of(15, 0), LocalTime.of(20, 0)));
        MvcResult santiManana = crear(b, b.combo().getId(), b.santi().getId(), b.juan().getId(), "2026-12-21T11:00", null);
        assertEquals(400, estado(santiManana), cuerpo(santiManana));
        assertTrue(ApiPruebaSoporte.json(santiManana, "$.mensaje").contains("fuera del horario"));
        MvcResult santiTarde = crear(b, b.combo().getId(), b.santi().getId(), b.juan().getId(), "2026-12-21T15:00", null);
        assertEquals(201, estado(santiTarde), cuerpo(santiTarde));
        assertEquals("2026-12-21T15:50", ApiPruebaSoporte.json(santiTarde, "$.fin"));

        // --- Bloqueos: negocio martes 12:00–13:00.
        bloqueo(b, null, LocalDateTime.of(2026, 12, 22, 12, 0), LocalDateTime.of(2026, 12, 22, 13, 0));
        MvcResult enBloqueo = crear(b, b.corte().getId(), b.leo().getId(), b.juan().getId(), "2026-12-22T12:30", null);
        assertEquals(400, estado(enBloqueo), cuerpo(enBloqueo));
        assertEquals("La cita se superpone con un bloqueo de la agenda", ApiPruebaSoporte.json(enBloqueo, "$.mensaje"));
        // Bordes: termina justo al inicio del bloqueo (11:30–12:00) y empieza justo al terminar (13:00) → permitidos.
        assertEquals(201, estado(crear(b, b.corte().getId(), b.leo().getId(), b.juan().getId(), "2026-12-22T11:30", null)));
        assertEquals(201, estado(crear(b, b.corte().getId(), b.leo().getId(), b.juan().getId(), "2026-12-22T13:00", null)));

        // Bloqueo de Leo (miércoles 16–17) bloquea a Leo pero no a Dani; bloqueo de Dani (jueves 10–11) no afecta a Leo.
        bloqueo(b, b.leo(), LocalDateTime.of(2026, 12, 23, 16, 0), LocalDateTime.of(2026, 12, 23, 17, 0));
        MvcResult leoBloqueado = crear(b, b.corte().getId(), b.leo().getId(), b.juan().getId(), "2026-12-23T16:00", null);
        assertEquals(400, estado(leoBloqueado), cuerpo(leoBloqueado));
        assertEquals("La cita se superpone con un bloqueo de la agenda", ApiPruebaSoporte.json(leoBloqueado, "$.mensaje"));
        MvcResult daniLibre = crear(b, b.corte().getId(), b.dani().getId(), b.juan().getId(), "2026-12-23T16:00", null);
        assertEquals(201, estado(daniLibre), cuerpo(daniLibre));
        bloqueo(b, b.dani(), LocalDateTime.of(2026, 12, 24, 10, 0), LocalDateTime.of(2026, 12, 24, 11, 0));
        assertEquals(201, estado(crear(b, b.corte().getId(), b.leo().getId(), b.juan().getId(), "2026-12-24T10:00", null)));

        // --- Servicio/barbero inactivos, no habilitado, inexistentes o de otro negocio.
        MvcResult servInactivo = crear(b, b.servicioInactivo().getId(), b.leo().getId(), b.juan().getId(), "2026-12-25T10:00", null);
        assertEquals(400, estado(servInactivo));
        assertEquals("El servicio no está activo", ApiPruebaSoporte.json(servInactivo, "$.mensaje"));
        MvcResult barbInactivo = crear(b, b.corte().getId(), b.inactivo().getId(), b.juan().getId(), "2026-12-25T10:00", null);
        assertEquals(400, estado(barbInactivo));
        assertEquals("El barbero no está activo", ApiPruebaSoporte.json(barbInactivo, "$.mensaje"));
        MvcResult noHabilitado = crear(b, b.cejas().getId(), b.dani().getId(), b.juan().getId(), "2026-12-25T10:00", null);
        assertEquals(400, estado(noHabilitado));
        assertEquals("El barbero no realiza este servicio", ApiPruebaSoporte.json(noHabilitado, "$.mensaje"));

        for (Object[] caso : new Object[][] {
                {999999L, b.leo().getId(), b.juan().getId(), "Servicio no encontrado"},
                {b.corte().getId(), 999999L, b.juan().getId(), "Barbero no encontrado"},
                {b.corte().getId(), b.leo().getId(), 999999L, "Cliente no encontrado"}}) {
            MvcResult r = crear(b, (Long) caso[0], (Long) caso[1], (Long) caso[2], "2026-12-25T10:00", null);
            assertEquals(404, estado(r), cuerpo(r));
            assertEquals(caso[3], ApiPruebaSoporte.json(r, "$.mensaje"));
        }
        // IDs de otro negocio → 404 (no revela si existen en otro negocio).
        List<Long> idsAjenos = jdbcTemplate.queryForList(
                "SELECT id FROM servicio WHERE nombre = 'Corte B'", Long.class);
        MvcResult servicioAjeno = crear(b, idsAjenos.get(0), b.leo().getId(), b.juan().getId(), "2026-12-25T10:00", null);
        assertEquals(404, estado(servicioAjeno));
        assertEquals("Servicio no encontrado", ApiPruebaSoporte.json(servicioAjeno, "$.mensaje"));
        Long barberoAjeno = jdbcTemplate.queryForObject("SELECT id FROM barbero WHERE nombre = 'Ajeno'", Long.class);
        MvcResult barberoAjenoR = crear(b, b.corte().getId(), barberoAjeno, b.juan().getId(), "2026-12-25T10:00", null);
        assertEquals(404, estado(barberoAjenoR));
        assertEquals("Barbero no encontrado", ApiPruebaSoporte.json(barberoAjenoR, "$.mensaje"));
        Long clienteAjeno = jdbcTemplate.queryForObject("SELECT id FROM cliente WHERE nombre = 'Cliente B'", Long.class);
        MvcResult clienteAjenoR = crear(b, b.corte().getId(), b.leo().getId(), clienteAjeno, "2026-12-25T10:00", null);
        assertEquals(404, estado(clienteAjenoR));
        assertEquals("Cliente no encontrado", ApiPruebaSoporte.json(clienteAjenoR, "$.mensaje"));

        // --- Validación del body.
        MvcResult vacio = ApiPruebaSoporte.postConSesion(mockMvc, CITAS, "{}", b.sesion());
        assertEquals(400, estado(vacio));
        assertEquals("Datos inválidos", ApiPruebaSoporte.json(vacio, "$.mensaje"));
        for (String campo : new String[] {"servicioId", "barberoId", "clienteId", "inicio"}) {
            assertTrue(ApiPruebaSoporte.jsonCrudo(vacio, "$.errores." + campo) != null, "error en " + campo);
        }
        MvcResult fechaMala = crear(b, b.corte().getId(), b.leo().getId(), b.juan().getId(), "21/12/2026 16:00", null);
        assertEquals(400, estado(fechaMala));
        assertEquals("Solicitud inválida", ApiPruebaSoporte.json(fechaMala, "$.mensaje"));

        // Solo se crearon las citas válidas: domingoOk, santiTarde, martes 11:30, martes 13:00, Dani miércoles, Leo jueves.
        assertEquals(6, citaRepository.count());
    }

    @Test
    void solapesAvisoNoLlegaForzarCruceYEstadosTerminales() throws Exception {
        Base b = preparar();

        // A: lunes 16:00–16:30 (Leo, corte 30).
        MvcResult rA = crear(b, b.corte().getId(), b.leo().getId(), b.juan().getId(), "2026-12-21T16:00", null);
        assertEquals(201, estado(rA), cuerpo(rA));
        long idA = numero(rA, "$.id");

        // B a las 16:15 cruza a A (CONFIRMADA sin aviso): 409 CRUCE_NO_PERMITIDO, también con forzarCruce=true.
        for (Boolean forzar : new Boolean[] {null, Boolean.FALSE, Boolean.TRUE}) {
            MvcResult r = crear(b, b.corte().getId(), b.leo().getId(), b.mario().getId(), "2026-12-21T16:15", forzar);
            assertEquals(409, estado(r), cuerpo(r));
            assertEquals("CRUCE_NO_PERMITIDO", ApiPruebaSoporte.json(r, "$.codigo"));
            assertTrue(ApiPruebaSoporte.json(r, "$.mensaje").length() > 10);
            assertEquals(1, ((List<?>) ApiPruebaSoporte.jsonCrudo(r, "$.cruces")).size());
            assertEquals(idA, ((Number) ApiPruebaSoporte.jsonCrudo(r, "$.cruces[0].citaId")).longValue());
            assertEquals("Juan P.", ApiPruebaSoporte.json(r, "$.cruces[0].clienteNombre"));
            assertEquals("2026-12-21T16:00", ApiPruebaSoporte.json(r, "$.cruces[0].inicio"));
            assertEquals("2026-12-21T16:30", ApiPruebaSoporte.json(r, "$.cruces[0].fin"));
        }
        assertEquals(1, citaRepository.count());

        // Marcar A "aún no llega" (sigue CONFIRMADA).
        MvcResult avisoA = ApiPruebaSoporte.postConSesion(mockMvc, CITAS + "/" + idA + "/aviso-no-llega", null, b.sesion());
        assertEquals(200, estado(avisoA), cuerpo(avisoA));
        assertEquals("CONFIRMADA", ApiPruebaSoporte.json(avisoA, "$.estado"));
        assertEquals("2026-12-21T10:10", ApiPruebaSoporte.json(avisoA, "$.avisoNoLlegaEn"));

        // B 16:15 sin forzar → 409 CRUCE_AUN_NO_LLEGA con cruces; con forzarCruce=true → 201.
        MvcResult sinForzar = crear(b, b.corte().getId(), b.leo().getId(), b.mario().getId(), "2026-12-21T16:15", null);
        assertEquals(409, estado(sinForzar), cuerpo(sinForzar));
        assertEquals("CRUCE_AUN_NO_LLEGA", ApiPruebaSoporte.json(sinForzar, "$.codigo"));
        assertEquals(idA, ((Number) ApiPruebaSoporte.jsonCrudo(sinForzar, "$.cruces[0].citaId")).longValue());
        assertEquals("Juan P.", ApiPruebaSoporte.json(sinForzar, "$.cruces[0].clienteNombre"));
        assertEquals("2026-12-21T16:00", ApiPruebaSoporte.json(sinForzar, "$.cruces[0].inicio"));
        assertEquals("2026-12-21T16:30", ApiPruebaSoporte.json(sinForzar, "$.cruces[0].fin"));
        assertEquals(1, citaRepository.count());

        MvcResult conForzar = crear(b, b.corte().getId(), b.leo().getId(), b.mario().getId(), "2026-12-21T16:15", true);
        assertEquals(201, estado(conForzar), cuerpo(conForzar));
        long idB = numero(conForzar, "$.id");
        assertEquals("CONFIRMADA", ApiPruebaSoporte.json(conForzar, "$.estado"));
        assertEquals(2, citaRepository.count());

        // C a las 16:20 cruza A (con aviso) y B (sin aviso): mezcla → CRUCE_NO_PERMITIDO aunque forzarCruce=true.
        MvcResult mezcla = crear(b, b.corte().getId(), b.leo().getId(), b.juan().getId(), "2026-12-21T16:20", true);
        assertEquals(409, estado(mezcla), cuerpo(mezcla));
        assertEquals("CRUCE_NO_PERMITIDO", ApiPruebaSoporte.json(mezcla, "$.codigo"));
        assertEquals(2, ((List<?>) ApiPruebaSoporte.jsonCrudo(mezcla, "$.cruces")).size());
        // Sin forzar tampoco (primero la regla de no permitido).
        MvcResult mezclaSinForzar = crear(b, b.corte().getId(), b.leo().getId(), b.juan().getId(), "2026-12-21T16:20", false);
        assertEquals(409, estado(mezclaSinForzar));
        assertEquals("CRUCE_NO_PERMITIDO", ApiPruebaSoporte.json(mezclaSinForzar, "$.codigo"));
        assertEquals(2, citaRepository.count());

        // B también con aviso: ahora C 16:20 sin forzar → CRUCE_AUN_NO_LLEGA; con forzar → 201.
        assertEquals(200, estado(ApiPruebaSoporte.postConSesion(
                mockMvc, CITAS + "/" + idB + "/aviso-no-llega", null, b.sesion())));
        MvcResult ambasAviso = crear(b, b.corte().getId(), b.leo().getId(), b.juan().getId(), "2026-12-21T16:20", null);
        assertEquals(409, estado(ambasAviso), cuerpo(ambasAviso));
        assertEquals("CRUCE_AUN_NO_LLEGA", ApiPruebaSoporte.json(ambasAviso, "$.codigo"));
        assertEquals(2, ((List<?>) ApiPruebaSoporte.jsonCrudo(ambasAviso, "$.cruces")).size());
        MvcResult rC = crear(b, b.corte().getId(), b.leo().getId(), b.juan().getId(), "2026-12-21T16:20", true);
        assertEquals(201, estado(rC), cuerpo(rC));
        long idC = numero(rC, "$.id");
        assertEquals("2026-12-21T16:50", ApiPruebaSoporte.json(rC, "$.fin"));
        assertEquals(3, citaRepository.count());

        // Tocar borde no es solape: D 16:50–17:20 justo cuando termina C (y B termina 16:45).
        MvcResult rD = crear(b, b.corte().getId(), b.leo().getId(), b.mario().getId(), "2026-12-21T16:50", null);
        assertEquals(201, estado(rD), cuerpo(rD));
        long idD = numero(rD, "$.id");

        // D: aviso → atender → finalizar (COMPLETADA). Una cita terminal no bloquea: E a las 16:50 → 201.
        assertEquals(200, estado(ApiPruebaSoporte.postConSesion(mockMvc, CITAS + "/" + idD + "/atender", null, b.sesion())));
        assertEquals(200, estado(ApiPruebaSoporte.postConSesion(mockMvc, CITAS + "/" + idD + "/finalizar", null, b.sesion())));
        MvcResult rE = crear(b, b.corte().getId(), b.leo().getId(), b.juan().getId(), "2026-12-21T16:50", null);
        assertEquals(201, estado(rE), cuerpo(rE));
        long idE = numero(rE, "$.id");

        // E: cancelar (CANCELADA) → tampoco ocupa: F a las 16:50 → 201; F no asistió → G a las 16:50 → 201.
        assertEquals(200, estado(ApiPruebaSoporte.postConSesion(mockMvc, CITAS + "/" + idE + "/cancelar", "{}", b.sesion())));
        MvcResult rF = crear(b, b.corte().getId(), b.leo().getId(), b.mario().getId(), "2026-12-21T16:50", null);
        assertEquals(201, estado(rF), cuerpo(rF));
        long idF = numero(rF, "$.id");
        assertEquals(200, estado(ApiPruebaSoporte.postConSesion(mockMvc, CITAS + "/" + idF + "/no-asistio", null, b.sesion())));
        MvcResult rG = crear(b, b.corte().getId(), b.leo().getId(), b.juan().getId(), "2026-12-21T16:50", null);
        assertEquals(201, estado(rG), cuerpo(rG));

        // A, B y C siguen activas (no se tocaron). Una cita PENDIENTE con aviso NO se puede cruzar.
        Cita pendiente = guardarCita(b.negocio(), b.mario(), b.leo(), b.corte(),
                LocalDateTime.of(2026, 12, 21, 18, 0), EstadoCita.PENDIENTE);
        pendiente.setAvisoNoLlegaEn(Instant.parse("2026-12-21T15:00:00Z"));
        citaRepository.saveAndFlush(pendiente);
        MvcResult cruzaPendiente = crear(b, b.corte().getId(), b.leo().getId(), b.juan().getId(), "2026-12-21T18:15", true);
        assertEquals(409, estado(cruzaPendiente), cuerpo(cruzaPendiente));
        assertEquals("CRUCE_NO_PERMITIDO", ApiPruebaSoporte.json(cruzaPendiente, "$.codigo"));
        assertEquals(pendiente.getId(), ((Number) ApiPruebaSoporte.jsonCrudo(cruzaPendiente, "$.cruces[0].citaId")).longValue());

        assertEquals(EstadoCita.CONFIRMADA, citaRepository.findById(idA).orElseThrow().getEstado());
        assertEquals(EstadoCita.CONFIRMADA, citaRepository.findById(idB).orElseThrow().getEstado());
        assertEquals(EstadoCita.CONFIRMADA, citaRepository.findById(idC).orElseThrow().getEstado());
        assertEquals(EstadoCita.COMPLETADA, citaRepository.findById(idD).orElseThrow().getEstado());
        assertEquals(EstadoCita.CANCELADA, citaRepository.findById(idE).orElseThrow().getEstado());
        assertEquals(EstadoCita.NO_ASISTIO, citaRepository.findById(idF).orElseThrow().getEstado());
    }

    @Test
    void dosCreacionesSimultaneasSoloUnaGana() throws Exception {
        Base b = preparar();
        Usuario admin = usuarioRepository.findByCorreoConNegocio("admin@brooklyn.pe").get(0);
        UsuarioPrincipal principal = UsuarioPrincipal.desde(admin);
        LocalDateTime inicio = LocalDateTime.of(2026, 12, 21, 16, 0);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch listos = new CountDownLatch(2);
        CountDownLatch salida = new CountDownLatch(1);
        try {
            List<Future<Object>> futuros = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                futuros.add(pool.submit(() -> {
                    listos.countDown();
                    salida.await(10, TimeUnit.SECONDS);
                    try {
                        return citaService.crear(principal, new CrearCitaRequest(
                                b.corte().getId(), b.leo().getId(), b.juan().getId(), inicio, false));
                    } catch (Exception ex) {
                        return ex;
                    }
                }));
            }
            assertTrue(listos.await(10, TimeUnit.SECONDS), "los dos hilos deben estar listos");
            salida.countDown();

            List<Object> resultados = new ArrayList<>();
            for (Future<Object> futuro : futuros) {
                resultados.add(futuro.get(30, TimeUnit.SECONDS));
            }
            long exitos = resultados.stream().filter(r -> r instanceof CitaDto).count();
            long conflictos = resultados.stream()
                    .filter(r -> r instanceof CruceCitaException c && CruceCitaException.NO_PERMITIDO.equals(c.getCodigo()))
                    .count();
            assertEquals(1, exitos, "resultados: " + resultados);
            assertEquals(1, conflictos, "resultados: " + resultados);
            Object conflicto = resultados.stream().filter(r -> r instanceof Exception).findFirst().orElseThrow();
            assertInstanceOf(CruceCitaException.class, conflicto);
        } finally {
            pool.shutdownNow();
        }

        // Solo una cita y una auditoría cita.crear en la base.
        assertEquals(1, citaRepository.count());
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auditoria WHERE accion = 'cita.crear'", Integer.class));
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
        return ((Number) JsonPath.read(ApiPruebaSoporte.cuerpo(r), ruta)).longValue();
    }

    private static int estado(MvcResult r) {
        return r.getResponse().getStatus();
    }

    private static String cuerpo(MvcResult r) throws Exception {
        return ApiPruebaSoporte.cuerpo(r);
    }
}
