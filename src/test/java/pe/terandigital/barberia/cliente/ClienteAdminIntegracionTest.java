package pe.terandigital.barberia.cliente;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;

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

import pe.terandigital.barberia.model.HorarioBarbero;
import pe.terandigital.barberia.model.HorarioNegocio;
import pe.terandigital.barberia.model.Auditoria;
import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.model.Servicio;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte.SesionPrueba;
import pe.terandigital.barberia.soporte.BaseIntegracionTest;
import pe.terandigital.barberia.model.RolUsuario;
import pe.terandigital.barberia.model.Usuario;

import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.model.EstadoCita;
/**
 * Clientes del panel: alta con normalización de teléfono (RN-01), duplicados 409, búsqueda por
 * nombre/teléfono, ficha con historial, edición, bloqueo/desbloqueo, auditoría, permisos,
 * aislamiento multi-negocio y bloqueo de uso en citas.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ClienteAdminIntegracionTest extends BaseIntegracionTest {

    private static final String RUTA = "/api/admin/clientes";
    private static final Instant AHORA = Instant.parse("2026-12-21T15:00:00Z"); // lunes 10:00 Lima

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

    private record Escenario(Negocio negocio, Usuario admin, Barbero leo, Usuario usuarioLeo, Servicio servicio) {
    }

    private Escenario prepararEscenario() {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        Usuario admin = guardarAdminDemo(negocio);
        Barbero leo = guardarBarbero(negocio, "Leo", true, 1);
        Usuario usuarioLeo = guardarUsuarioBarbero(negocio, leo, "leo@brooklyn.pe", "Barbero2026!", true);
        Servicio servicio = guardarServicio(negocio, "Corte clásico", "25.00", 30, 1, true);
        asignarDirecto(servicio.getId(), leo.getId());

        for (int dia = 1; dia <= 7; dia++) {
            LocalTime fin = dia == 7 ? LocalTime.of(15, 0) : LocalTime.of(21, 0);
            horarioNegocioRepository.save(new HorarioNegocio(negocio, dia, LocalTime.of(10, 0), fin));
            horarioBarberoRepository.save(new HorarioBarbero(negocio, leo, dia, LocalTime.of(10, 0), fin));
        }
        return new Escenario(negocio, admin, leo, usuarioLeo, servicio);
    }

    @Test
    void crearClienteNormalizaTelefonoYRechazaDuplicadosEInvalidos() throws Exception {
        Escenario e = prepararEscenario();
        SesionPrueba sesion = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");

        // Alta feliz: nombre con espacios sobrantes y celular en formato local con espacios.
        MvcResult creado = ApiPruebaSoporte.postConSesion(mockMvc, RUTA,
                "{\"nombre\":\"  Juan   Pérez \",\"telefono\":\"912 345 678\"}", sesion);
        assertEquals(201, estado(creado), cuerpo(creado));
        long idJuan = numero(creado, "$.id");
        assertEquals("Juan Pérez", ApiPruebaSoporte.json(creado, "$.nombre"));
        assertEquals("+51912345678", ApiPruebaSoporte.json(creado, "$.telefono"));
        assertEquals(false, ApiPruebaSoporte.jsonCrudo(creado, "$.bloqueado"));
        assertEquals(0, ((Number) ApiPruebaSoporte.jsonCrudo(creado, "$.noShowTotal")).intValue());
        assertEquals(0, ((Number) ApiPruebaSoporte.jsonCrudo(creado, "$.citasCount")).intValue());
        assertNull(ApiPruebaSoporte.jsonCrudo(creado, "$.bloqueadoEn"));
        assertNull(ApiPruebaSoporte.jsonCrudo(creado, "$.notas"));
        assertNotNull(ApiPruebaSoporte.json(creado, "$.creadoEn"));
        assertEquals("+51912345678",
                jdbcTemplate.queryForObject("SELECT telefono_e164 FROM cliente WHERE id = ?", String.class, idJuan));

        // Duplicados con los otros formatos aceptados → 409.
        for (String telefono : new String[] {"+51 912-345-678", "51912345678", "912345678"}) {
            MvcResult dup = ApiPruebaSoporte.postConSesion(mockMvc, RUTA,
                    "{\"nombre\":\"Otro Juan\",\"telefono\":\"" + telefono + "\"}", sesion);
            assertEquals(409, estado(dup), cuerpo(dup));
            assertEquals("Ya existe un cliente con ese teléfono en este negocio",
                    ApiPruebaSoporte.json(dup, "$.mensaje"));
        }
        assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM cliente", Integer.class));

        // Más formatos válidos: 9 dígitos y +51.
        MvcResult creado2 = ApiPruebaSoporte.postConSesion(mockMvc, RUTA,
                "{\"nombre\":\"Ana Torres\",\"telefono\":\"900-000-001\"}", sesion);
        assertEquals(201, estado(creado2), cuerpo(creado2));
        assertEquals("+51900000001", ApiPruebaSoporte.json(creado2, "$.telefono"));
        MvcResult creado3 = ApiPruebaSoporte.postConSesion(mockMvc, RUTA,
                "{\"nombre\":\"Bruno Díaz\",\"telefono\":\"+51900000002\"}", sesion);
        assertEquals(201, estado(creado3), cuerpo(creado3));
        assertEquals("+51900000002", ApiPruebaSoporte.json(creado3, "$.telefono"));

        // Teléfonos inválidos (fijos, longitud incorrecta, otro país) → 400 con mensaje claro.
        for (String telefono : new String[] {
                "123456789", "812345678", "91234567", "9123456789", "+1 912 345 678", "abc"}) {
            MvcResult malo = ApiPruebaSoporte.postConSesion(mockMvc, RUTA,
                    "{\"nombre\":\"Malo\",\"telefono\":\"" + telefono + "\"}", sesion);
            assertEquals(400, estado(malo), "teléfono " + telefono + ": " + cuerpo(malo));
            assertTrue(ApiPruebaSoporte.json(malo, "$.mensaje").contains("celular peruano"));
        }

        // Validaciones de campos: body vacío → 400 con errores por campo; nombre en blanco.
        MvcResult vacio = ApiPruebaSoporte.postConSesion(mockMvc, RUTA, "{}", sesion);
        assertEquals(400, estado(vacio));
        assertEquals("Datos inválidos", ApiPruebaSoporte.json(vacio, "$.mensaje"));
        assertTrue(ApiPruebaSoporte.jsonCrudo(vacio, "$.errores.nombre") != null);
        assertTrue(ApiPruebaSoporte.jsonCrudo(vacio, "$.errores.telefono") != null);

        MvcResult nombreBlanco = ApiPruebaSoporte.postConSesion(mockMvc, RUTA,
                "{\"nombre\":\"   \",\"telefono\":\"911111111\"}", sesion);
        assertEquals(400, estado(nombreBlanco));
        assertTrue(ApiPruebaSoporte.jsonCrudo(nombreBlanco, "$.errores.nombre") != null);

        MvcResult jsonMalo = ApiPruebaSoporte.postConSesion(mockMvc, RUTA, "{", sesion);
        assertEquals(400, estado(jsonMalo));
        assertEquals("Solicitud inválida", ApiPruebaSoporte.json(jsonMalo, "$.mensaje"));

        assertEquals(3, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM cliente", Integer.class));

        // Auditoría de las altas exitosas: cliente.crear con usuario admin y datos breves.
        List<Auditoria> auditorias = auditoriaRepository
                .findByNegocioIdAndEntidadAndEntidadIdOrderByCreadoEnAscIdAsc(e.negocio().getId(), "cliente", idJuan);
        assertEquals(1, auditorias.size());
        assertEquals("cliente.crear", auditorias.get(0).getAccion());
        assertEquals(e.admin().getId(), jdbcTemplate.queryForObject(
                "SELECT usuario_id FROM auditoria WHERE id = ?", Long.class, auditorias.get(0).getId()));
        assertTrue(auditorias.get(0).getDatosJson().contains("+51912345678"));
        assertFalse(auditorias.get(0).getDatosJson().toLowerCase().contains("contrasena"));
        List<Auditoria> auditoriasNegocio = auditoriaRepository.findByNegocioIdOrderByCreadoEnAscIdAsc(e.negocio().getId());
        assertEquals(4, auditoriasNegocio.size(), "3 altas de cliente + 1 login auditado");
        assertTrue(auditoriasNegocio.stream().anyMatch((a) -> "auth.login".equals(a.getAccion())));
    }

    @Test
    void buscarPorNombreYTelefonoListaYDetalleConHistorial() throws Exception {
        Escenario e = prepararEscenario();
        SesionPrueba sesion = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");

        long idAna = crearCliente(sesion, "Ana Torres", "911111111");
        long idBruno = crearCliente(sesion, "Bruno Díaz", "922222222");
        long idCarla = crearCliente(sesion, "Carla Ríos", "933333333");

        // Sin buscar: todos, ordenados por nombre.
        mockMvc.perform(get(RUTA).session(sesion.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].nombre").value("Ana Torres"))
                .andExpect(jsonPath("$[1].nombre").value("Bruno Díaz"))
                .andExpect(jsonPath("$[2].nombre").value("Carla Ríos"));

        // Por nombre (sin distinguir mayúsculas ni tildes de escritura simple: "ana").
        mockMvc.perform(get(RUTA).param("buscar", "ana").session(sesion.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(idAna));
        mockMvc.perform(get(RUTA).param("buscar", "RÍOS").session(sesion.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(idCarla));

        // Por teléfono con espacios/guiones o con +51: encuentra al cliente correcto.
        mockMvc.perform(get(RUTA).param("buscar", "922 222").session(sesion.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(idBruno));
        mockMvc.perform(get(RUTA).param("buscar", "+51933333333").session(sesion.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(idCarla));
        // Comodines LIKE se escapan (no devuelve todo).
        mockMvc.perform(get(RUTA).param("buscar", "%").session(sesion.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
        mockMvc.perform(get(RUTA).param("buscar", "zzz").session(sesion.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        // Historial: dos citas de Ana (una anterior y una posterior) se listan por inicio descendente.
        Cliente ana = clienteRepository.findById(idAna).orElseThrow();
        guardarCita(e.negocio(), ana, e.leo(), e.servicio(),
                java.time.LocalDateTime.of(2026, 12, 21, 16, 0), pe.terandigital.barberia.model.EstadoCita.CONFIRMADA);
        guardarCita(e.negocio(), ana, e.leo(), e.servicio(),
                java.time.LocalDateTime.of(2026, 12, 22, 11, 0), pe.terandigital.barberia.model.EstadoCita.CONFIRMADA);

        mockMvc.perform(get(RUTA + "/" + idAna).session(sesion.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(idAna))
                .andExpect(jsonPath("$.nombre").value("Ana Torres"))
                .andExpect(jsonPath("$.telefono").value("+51911111111"))
                .andExpect(jsonPath("$.citasCount").value(2))
                .andExpect(jsonPath("$.citas", hasSize(2)))
                .andExpect(jsonPath("$.citas[0].inicio").value("2026-12-22T11:00"))
                .andExpect(jsonPath("$.citas[0].cliente.nombre").value("Ana Torres"))
                .andExpect(jsonPath("$.citas[0].cliente.telefono").value("+51911111111"))
                .andExpect(jsonPath("$.citas[0].barberoNombre").value("Leo"))
                .andExpect(jsonPath("$.citas[0].servicioNombre").value("Corte clásico"))
                .andExpect(jsonPath("$.citas[0].estado").value("CONFIRMADA"))
                .andExpect(jsonPath("$.citas[1].inicio").value("2026-12-21T16:00"));

        // La lista también trae la cantidad de citas.
        mockMvc.perform(get(RUTA).param("buscar", "Ana").session(sesion.sesion()))
                .andExpect(jsonPath("$[0].citasCount").value(2));

        // Detalle de otro cliente sin citas.
        mockMvc.perform(get(RUTA + "/" + idCarla).session(sesion.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.citasCount").value(0))
                .andExpect(jsonPath("$.citas", hasSize(0)));
    }

    @Test
    void editarNotasBloquearYDesbloquearAuditan() throws Exception {
        Escenario e = prepararEscenario();
        SesionPrueba sesion = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");
        long id = crearCliente(sesion, "Diego M.", "944444444");

        // Editar nombre y notas (trim; notas vacías → null).
        MvcResult editado = ApiPruebaSoporte.putConSesion(mockMvc, RUTA + "/" + id,
                "{\"nombre\":\"  Diego  Martínez \",\"notas\":\"  Prefiere fade bajo  \"}", sesion);
        assertEquals(200, estado(editado), cuerpo(editado));
        assertEquals("Diego Martínez", ApiPruebaSoporte.json(editado, "$.nombre"));
        assertEquals("Prefiere fade bajo", ApiPruebaSoporte.json(editado, "$.notas"));
        assertEquals("cliente.editar", ultimaAuditoria(e.negocio().getId(), "cliente", id).getAccion());

        MvcResult notasVacias = ApiPruebaSoporte.putConSesion(mockMvc, RUTA + "/" + id,
                "{\"nombre\":\"Diego Martínez\",\"notas\":\"   \"}", sesion);
        assertEquals(200, estado(notasVacias), cuerpo(notasVacias));
        assertNull(ApiPruebaSoporte.jsonCrudo(notasVacias, "$.notas"));

        MvcResult nombreVacio = ApiPruebaSoporte.putConSesion(mockMvc, RUTA + "/" + id,
                "{\"nombre\":\" \",\"notas\":null}", sesion);
        assertEquals(400, estado(nombreVacio));
        assertTrue(ApiPruebaSoporte.jsonCrudo(nombreVacio, "$.errores.nombre") != null);

        // Bloquear: setea bloqueadoEn y audita una sola vez (idempotente).
        MvcResult bloqueado = ApiPruebaSoporte.postConSesion(mockMvc, RUTA + "/" + id + "/bloquear", null, sesion);
        assertEquals(200, estado(bloqueado), cuerpo(bloqueado));
        assertEquals(true, ApiPruebaSoporte.jsonCrudo(bloqueado, "$.bloqueado"));
        assertNotNull(ApiPruebaSoporte.json(bloqueado, "$.bloqueadoEn"));
        MvcResult bloqueadoOtraVez = ApiPruebaSoporte.postConSesion(mockMvc, RUTA + "/" + id + "/bloquear", null, sesion);
        assertEquals(200, estado(bloqueadoOtraVez), cuerpo(bloqueadoOtraVez));
        assertEquals(1, contarAuditoria(e.negocio().getId(), "cliente.bloquear", id));

        // Desbloquear: limpia bloqueadoEn y audita una sola vez.
        MvcResult desbloqueado = ApiPruebaSoporte.postConSesion(mockMvc, RUTA + "/" + id + "/desbloquear", null, sesion);
        assertEquals(200, estado(desbloqueado), cuerpo(desbloqueado));
        assertEquals(false, ApiPruebaSoporte.jsonCrudo(desbloqueado, "$.bloqueado"));
        assertNull(ApiPruebaSoporte.jsonCrudo(desbloqueado, "$.bloqueadoEn"));
        ApiPruebaSoporte.postConSesion(mockMvc, RUTA + "/" + id + "/desbloquear", null, sesion);
        assertEquals(1, contarAuditoria(e.negocio().getId(), "cliente.desbloquear", id));

        List<Auditoria> todas = auditoriaRepository
                .findByNegocioIdAndEntidadAndEntidadIdOrderByCreadoEnAscIdAsc(e.negocio().getId(), "cliente", id);
        assertEquals(List.of("cliente.crear", "cliente.editar", "cliente.editar", "cliente.bloquear", "cliente.desbloquear"),
                todas.stream().map(Auditoria::getAccion).toList());
        assertTrue(todas.stream().allMatch(a -> jdbcTemplate.queryForObject(
                "SELECT usuario_id FROM auditoria WHERE id = ?", Long.class, a.getId()).equals(e.admin().getId())));
    }

    @Test
    void permisosAislamientoYClienteBloqueadoNoSeUsaParaCrearCita() throws Exception {
        Escenario e = prepararEscenario();
        long id = crearCliente(ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!"),
                "Cliente Brooklyn", "955555555");

        Negocio negocioB = guardarNegocio("otra", "Otra Barbería");
        guardarAdmin(negocioB, "admin@otra.pe", "OtraClave2026!", "Admin B", RolUsuario.DUENO, true);
        Barbero santi = guardarBarbero(negocioB, "Santi", true, 1);
        guardarUsuarioBarbero(negocioB, santi, "santi@otra.pe", "Barbero2026!", true);

        // Sin sesión → 401.
        mockMvc.perform(get(RUTA))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.mensaje").value("No autenticado"));
        // BARBERO → 403 en todo /api/admin/clientes.
        SesionPrueba sesionBarbero = ApiPruebaSoporte.iniciarSesion(mockMvc, "leo@brooklyn.pe", "Barbero2026!");
        for (String ruta : new String[] {RUTA, RUTA + "/" + id}) {
            mockMvc.perform(get(ruta).session(sesionBarbero.sesion()))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.mensaje").value("Acceso denegado"));
        }
        assertEquals(403, estado(ApiPruebaSoporte.postConSesion(mockMvc, RUTA,
                "{\"nombre\":\"X\",\"telefono\":\"911111111\"}", sesionBarbero)));
        assertEquals(403, estado(ApiPruebaSoporte.putConSesion(mockMvc, RUTA + "/" + id,
                "{\"nombre\":\"X\",\"notas\":null}", sesionBarbero)));
        assertEquals(403, estado(ApiPruebaSoporte.postConSesion(mockMvc, RUTA + "/" + id + "/bloquear", null, sesionBarbero)));

        // Dueño de A sin CSRF → 403 y nada cambia.
        SesionPrueba sesionA = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");
        MvcResult sinCsrf = mockMvc.perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(RUTA)
                                .session(sesionA.sesion())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"nombre\":\"Sin CSRF\",\"telefono\":\"966666666\"}"))
                .andReturn();
        assertEquals(403, estado(sinCsrf));
        assertEquals("Token CSRF inválido o ausente", ApiPruebaSoporte.json(sinCsrf, "$.mensaje"));

        // Otro negocio: no ve ni accede al cliente de A → 404 sin revelar existencia.
        SesionPrueba sesionB = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@otra.pe", "OtraClave2026!");
        mockMvc.perform(get(RUTA).session(sesionB.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
        mockMvc.perform(get(RUTA + "/" + id).session(sesionB.sesion()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.mensaje").value("Cliente no encontrado"));
        for (MvcResult r : new MvcResult[] {
                ApiPruebaSoporte.putConSesion(mockMvc, RUTA + "/" + id,
                        "{\"nombre\":\"Hack\",\"notas\":null}", sesionB),
                ApiPruebaSoporte.postConSesion(mockMvc, RUTA + "/" + id + "/bloquear", null, sesionB),
                ApiPruebaSoporte.postConSesion(mockMvc, RUTA + "/" + id + "/desbloquear", null, sesionB)}) {
            assertEquals(404, estado(r), cuerpo(r));
            assertEquals("Cliente no encontrado", ApiPruebaSoporte.json(r, "$.mensaje"));
        }
        // El mismo teléfono en otro negocio sí se puede registrar.
        MvcResult enB = ApiPruebaSoporte.postConSesion(mockMvc, RUTA,
                "{\"nombre\":\"Cliente B\",\"telefono\":\"955555555\"}", sesionB);
        assertEquals(201, estado(enB), cuerpo(enB));

        // Cliente bloqueado no se puede usar en POST /api/admin/citas.
        ApiPruebaSoporte.postConSesion(mockMvc, RUTA + "/" + id + "/bloquear", null, sesionA);
        String citaBody = """
                {"servicioId":%d,"barberoId":%d,"clienteId":%d,"inicio":"2026-12-21T16:00"}
                """.formatted(e.servicio().getId(), e.leo().getId(), id);
        MvcResult bloqueada = ApiPruebaSoporte.postConSesion(mockMvc, "/api/admin/citas", citaBody, sesionA);
        assertEquals(400, estado(bloqueada), cuerpo(bloqueada));
        assertTrue(ApiPruebaSoporte.json(bloqueada, "$.mensaje").toLowerCase().contains("bloqueado"));
        assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM cita", Integer.class));

        // Cliente de otro negocio en cita de A → 404; cita con cliente propio de B tampoco existe en A.
        ApiPruebaSoporte.postConSesion(mockMvc, RUTA + "/" + id + "/desbloquear", null, sesionA);
        long idB = ((Number) ApiPruebaSoporte.jsonCrudo(enB, "$.id")).longValue();
        MvcResult clienteAjeno = ApiPruebaSoporte.postConSesion(mockMvc, "/api/admin/citas",
                """
                {"servicioId":%d,"barberoId":%d,"clienteId":%d,"inicio":"2026-12-21T16:00"}
                """.formatted(e.servicio().getId(), e.leo().getId(), idB), sesionA);
        assertEquals(404, estado(clienteAjeno), cuerpo(clienteAjeno));
        assertEquals("Cliente no encontrado", ApiPruebaSoporte.json(clienteAjeno, "$.mensaje"));

        // Desbloqueado, la cita manual se crea normalmente (201, CONFIRMADA).
        MvcResult ok = ApiPruebaSoporte.postConSesion(mockMvc, "/api/admin/citas", citaBody, sesionA);
        assertEquals(201, estado(ok), cuerpo(ok));
        assertEquals("CONFIRMADA", ApiPruebaSoporte.json(ok, "$.estado"));
        assertEquals(id, ((Number) ApiPruebaSoporte.jsonCrudo(ok, "$.cliente.id")).longValue());
    }

    // ------------------------------------------------------------------ Helpers

    private long crearCliente(SesionPrueba sesion, String nombre, String telefono) throws Exception {
        MvcResult r = ApiPruebaSoporte.postConSesion(mockMvc, RUTA,
                "{\"nombre\":\"" + nombre + "\",\"telefono\":\"" + telefono + "\"}", sesion);
        assertEquals(201, estado(r), cuerpo(r));
        return numero(r, "$.id");
    }

    private Auditoria ultimaAuditoria(Long negocioId, String entidad, Long entidadId) {
        List<Auditoria> lista = auditoriaRepository
                .findByNegocioIdAndEntidadAndEntidadIdOrderByCreadoEnAscIdAsc(negocioId, entidad, entidadId);
        return lista.get(lista.size() - 1);
    }

    private int contarAuditoria(Long negocioId, String accion, Long entidadId) {
        return auditoriaRepository.findByNegocioIdAndEntidadAndEntidadIdOrderByCreadoEnAscIdAsc(
                        negocioId, "cliente", entidadId).stream()
                .filter(a -> a.getAccion().equals(accion))
                .toList().size();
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
