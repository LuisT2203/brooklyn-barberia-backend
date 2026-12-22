package pe.terandigital.barberia.fidelidad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.security.UsuarioPrincipal;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;

import pe.terandigital.barberia.dto.RegistrarVisitaRequest;
import pe.terandigital.barberia.dto.SelloOperacionResponse;
import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.model.Servicio;
import pe.terandigital.barberia.service.SelloService;
/**
 * Registro de visitas sin cita (dueño y barbero): +1 sello con actor y contexto correctos,
 * idempotencia por clave, permisos cruzados 403/401, fidelidad inactiva 409, validaciones y
 * concurrencia de doble toque.
 */
class VisitasSellosIntegracionTest extends FidelidadBaseIntegracionTest {

    @Autowired
    private SelloService selloService;

    @Test
    void duenoRegistraVisitaConActorContextoIdempotenciaYAuditoria() throws Exception {
        var sesion = sesionDueno();
        ClienteCreado cliente = crearCliente(sesion, "Juan Visita", "987000011");
        String clave = "visita-admin-0001";

        MvcResult r = postCon(sesion, "/api/admin/clientes/" + cliente.id() + "/visitas",
                jsonVisitaAdmin(corte.getId(), leo.getId(), clave));
        assertEquals(201, estado(r), cuerpo(r));
        long eventoId = numero(r, "$.eventoId");
        assertEquals("VISITA_LOCAL", texto(r, "$.tipo"));
        assertEquals(1, numero(r, "$.delta"));
        assertEquals(1, numero(r, "$.sellosActuales"));
        assertEquals(10, numero(r, "$.sellosRequeridos"));
        assertEquals("Corte gratis", texto(r, "$.premio"));
        assertEquals(false, booleano(r, "$.premioListo"));
        assertEquals(true, booleano(r, "$.programaActivo"));
        assertEquals(false, booleano(r, "$.replay"));
        assertEquals(admin.getId(), numero(r, "$.registradoPor.usuarioId"));
        assertEquals("Administrador Brooklyn", texto(r, "$.registradoPor.nombre"));
        assertEquals("DUENO", texto(r, "$.registradoPor.rol"));

        // Misma clave + mismo cliente → 200 con el evento existente, sin duplicar.
        MvcResult replay = postCon(sesion, "/api/admin/clientes/" + cliente.id() + "/visitas",
                jsonVisitaAdmin(corte.getId(), leo.getId(), clave));
        assertEquals(200, estado(replay), cuerpo(replay));
        assertEquals(eventoId, numero(replay, "$.eventoId"));
        assertEquals(true, booleano(replay, "$.replay"));
        assertEquals(1, numero(replay, "$.sellosActuales"));
        assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM evento_sello", Integer.class));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auditoria WHERE accion = 'sello.registrar_visita'", Integer.class));

        // Evento y auditoría en base: actor dueño, contexto, clave y fecha.
        assertEquals(admin.getId(), jdbcTemplate.queryForObject("SELECT usuario_id FROM evento_sello", Long.class));
        assertEquals(corte.getId(), jdbcTemplate.queryForObject("SELECT servicio_id FROM evento_sello", Long.class));
        assertEquals(leo.getId(), jdbcTemplate.queryForObject("SELECT barbero_id FROM evento_sello", Long.class));
        assertEquals(clave, jdbcTemplate.queryForObject("SELECT clave_idempotencia FROM evento_sello", String.class));
        Long auditoriaUsuario = jdbcTemplate.queryForObject(
                "SELECT usuario_id FROM auditoria WHERE accion = 'sello.registrar_visita' AND entidad_id = ?",
                Long.class, eventoId);
        assertEquals(admin.getId(), auditoriaUsuario);
        String datos = jdbcTemplate.queryForObject(
                "SELECT datos_json FROM auditoria WHERE accion = 'sello.registrar_visita' AND entidad_id = ?",
                String.class, eventoId).replaceAll("\\s+", "");
        assertTrue(datos.contains("\"eventoId\":" + eventoId), datos);
        assertTrue(datos.contains("\"clienteId\":" + cliente.id()), datos);
        assertTrue(datos.contains("\"delta\":1"), datos);

        // Historial admin: actor dueño, contexto y fecha/hora.
        MvcResult historial = getCon(sesion, "/api/admin/clientes/" + cliente.id() + "/sellos");
        assertEquals(200, estado(historial), cuerpo(historial));
        assertEquals(1, numero(historial, "$.sellosActuales"));
        assertEquals(1, numero(historial, "$.eventos.length()"));
        assertEquals(eventoId, numero(historial, "$.eventos[0].id"));
        assertEquals("VISITA_LOCAL", texto(historial, "$.eventos[0].tipo"));
        assertEquals(1, numero(historial, "$.eventos[0].delta"));
        assertNull(ApiPruebaSoporte.jsonCrudo(historial, "$.eventos[0].motivo"));
        assertNull(ApiPruebaSoporte.jsonCrudo(historial, "$.eventos[0].citaId"));
        assertEquals("2026-12-21T10:10", texto(historial, "$.eventos[0].fecha"));
        assertEquals("Corte clásico", texto(historial, "$.eventos[0].servicioNombre"));
        assertEquals("Leo", texto(historial, "$.eventos[0].barberoNombre"));
        assertEquals("Administrador Brooklyn", texto(historial, "$.eventos[0].registradoPor.nombre"));
        assertEquals("DUENO", texto(historial, "$.eventos[0].registradoPor.rol"));

        // Visita sin servicio ni barbero (contexto opcional) con clave nueva.
        MvcResult minima = postCon(sesion, "/api/admin/clientes/" + cliente.id() + "/visitas",
                jsonVisitaAdmin(null, null, "visita-admin-0002"));
        assertEquals(201, estado(minima), cuerpo(minima));
        assertEquals(2, numero(minima, "$.sellosActuales"));
        assertNull(jdbcTemplate.queryForObject(
                "SELECT servicio_id FROM evento_sello WHERE clave_idempotencia = 'visita-admin-0002'", Long.class));
        assertNull(jdbcTemplate.queryForObject(
                "SELECT barbero_id FROM evento_sello WHERE clave_idempotencia = 'visita-admin-0002'", Long.class));

        // Clave reutilizada para otro cliente → 409 y no crea evento.
        ClienteCreado otro = crearCliente(sesion, "Otro Cliente", "987000012");
        MvcResult reutilizada = postCon(sesion, "/api/admin/clientes/" + otro.id() + "/visitas",
                jsonVisitaAdmin(null, null, clave));
        assertEquals(409, estado(reutilizada), cuerpo(reutilizada));
        assertEquals("CLAVE_IDEMPOTENCIA_REUTILIZADA", texto(reutilizada, "$.codigo"));
        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM evento_sello WHERE cliente_id = ?", Integer.class, otro.id()));

        // Validaciones de clave, servicio y barbero.
        String[] clavesInvalidas = {null, "", "   ", "corta", "x".repeat(65), "clave con espacio", "clave/raras!"};
        for (String mala : clavesInvalidas) {
            MvcResult invalida = postCon(sesion, "/api/admin/clientes/" + cliente.id() + "/visitas",
                    jsonVisitaAdmin(null, null, mala));
            assertEquals(400, estado(invalida), "clave " + mala + " → " + cuerpo(invalida));
        }
        MvcResult bodyVacio = postCon(sesion, "/api/admin/clientes/" + cliente.id() + "/visitas", "{}");
        assertEquals(400, estado(bodyVacio));
        assertEquals(400, estado(postCon(sesion, "/api/admin/clientes/" + cliente.id() + "/visitas",
                jsonVisitaAdmin(servicioInactivo.getId(), null, "visita-admin-0003"))));
        // Servicio/barbero de otro negocio → 404; cliente de otro negocio → 404.
        var sesionOtro = sesionOtroDueno();
        ClienteCreado clienteOtro = crearCliente(sesionOtro, "Cliente Otra", "987000013");
        assertEquals(404, estado(postCon(sesion, "/api/admin/clientes/" + cliente.id() + "/visitas",
                jsonVisitaAdmin(servicioOtro.getId(), null, "visita-admin-0004"))));
        assertEquals(404, estado(postCon(sesion, "/api/admin/clientes/" + cliente.id() + "/visitas",
                jsonVisitaAdmin(null, barberoOtro.getId(), "visita-admin-0005"))));
        MvcResult clienteAjeno = postCon(sesion, "/api/admin/clientes/" + clienteOtro.id() + "/visitas",
                jsonVisitaAdmin(null, null, "visita-admin-0006"));
        assertEquals(404, estado(clienteAjeno), cuerpo(clienteAjeno));
        assertEquals("Cliente no encontrado", texto(clienteAjeno, "$.mensaje"));

        // Programa inactivo → 409 FIDELIDAD_INACTIVA para claves nuevas; un replay ya existente sigue OK.
        fijarConfig(10, false);
        MvcResult inactiva = postCon(sesion, "/api/admin/clientes/" + cliente.id() + "/visitas",
                jsonVisitaAdmin(null, null, "visita-admin-0007"));
        assertEquals(409, estado(inactiva), cuerpo(inactiva));
        assertEquals("FIDELIDAD_INACTIVA", texto(inactiva, "$.codigo"));
        MvcResult replayInactiva = postCon(sesion, "/api/admin/clientes/" + cliente.id() + "/visitas",
                jsonVisitaAdmin(corte.getId(), leo.getId(), clave));
        assertEquals(200, estado(replayInactiva), cuerpo(replayInactiva));
        assertEquals(true, booleano(replayInactiva, "$.replay"));
        assertEquals(2, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM evento_sello WHERE cliente_id = ?", Integer.class, cliente.id()));
    }

    @Test
    void barberoRegistraVisitaConSuBarberoDeSesionYDtoAcotado() throws Exception {
        var sesionDueno = sesionDueno();
        ClienteCreado cliente = crearCliente(sesionDueno, "María García López", "987000021");
        var sesionLeo = sesionLeo();

        // Servicios activos del barbero para el selector opcional (solo los suyos y activos).
        MvcResult servicios = getCon(sesionLeo, "/api/barbero/servicios");
        assertEquals(200, estado(servicios), cuerpo(servicios));
        assertEquals(3, numero(servicios, "$.length()"));
        assertEquals(corte.getId(), numero(servicios, "$[0].id"));
        assertEquals("Corte clásico", texto(servicios, "$[0].nombre"));
        assertEquals("Corte fade", texto(servicios, "$[1].nombre"));
        assertEquals("Cejas", texto(servicios, "$[2].nombre"));

        // Búsqueda por token: DTO acotado sin teléfono, token, código, notas ni historial.
        MvcResult buscaToken = postCon(sesionLeo, "/api/barbero/tarjetas/buscar", jsonBuscar(null, cliente.token()));
        assertEquals(200, estado(buscaToken), cuerpo(buscaToken));
        assertEquals(cliente.id(), numero(buscaToken, "$.clienteId"));
        assertEquals("María García López", texto(buscaToken, "$.nombre"));
        assertEquals(0, numero(buscaToken, "$.sellosActuales"));
        assertEquals(10, numero(buscaToken, "$.sellosRequeridos"));
        assertEquals("Corte gratis", texto(buscaToken, "$.premio"));
        assertEquals(false, booleano(buscaToken, "$.premioListo"));
        assertEquals(true, booleano(buscaToken, "$.programaActivo"));
        String bodyBusqueda = cuerpo(buscaToken);
        for (String prohibido : new String[] {
                "987000021", cliente.token(), cliente.codigo(), "telefono", "tarjetaToken",
                "tarjetaCodigo", "notas", "eventos", "bloqueado", "correo"}) {
            assertFalse(bodyBusqueda.contains(prohibido), "DTO del barbero no debe incluir " + prohibido);
        }
        // Búsqueda por código (minúsculas y espacios) → mismo resultado.
        MvcResult buscaCodigo = postCon(sesionLeo, "/api/barbero/tarjetas/buscar",
                jsonBuscar("  " + cliente.codigo().toLowerCase() + " ", null));
        assertEquals(200, estado(buscaCodigo), cuerpo(buscaCodigo));
        assertEquals(cliente.id(), numero(buscaCodigo, "$.clienteId"));

        // Registrar visita: el barberoId del body (intento de forzar a Santi) se ignora; manda Leo.
        String bodyVisita = "{"
                + "\"servicioId\":" + corte.getId() + ","
                + "\"claveIdempotencia\":\"visita-leo-0001\","
                + "\"barberoId\":" + santi.getId()
                + "}";
        MvcResult r = postCon(sesionLeo, "/api/barbero/clientes/" + cliente.id() + "/visitas", bodyVisita);
        assertEquals(201, estado(r), cuerpo(r));
        long eventoId = numero(r, "$.eventoId");
        assertEquals("VISITA_LOCAL", texto(r, "$.tipo"));
        assertEquals(1, numero(r, "$.delta"));
        assertEquals(1, numero(r, "$.sellosActuales"));
        assertEquals(false, booleano(r, "$.replay"));
        assertEquals(usuarioLeo.getId(), numero(r, "$.registradoPor.usuarioId"));
        assertEquals("Leo", texto(r, "$.registradoPor.nombre"));
        assertEquals("BARBERO", texto(r, "$.registradoPor.rol"));
        assertEquals("leo@brooklyn.pe", texto(r, "$.registradoPor.correo"));

        assertEquals(usuarioLeo.getId(), jdbcTemplate.queryForObject("SELECT usuario_id FROM evento_sello", Long.class));
        assertEquals(leo.getId(), jdbcTemplate.queryForObject("SELECT barbero_id FROM evento_sello", Long.class));
        assertEquals(corte.getId(), jdbcTemplate.queryForObject("SELECT servicio_id FROM evento_sello", Long.class));
        assertEquals(usuarioLeo.getId(), jdbcTemplate.queryForObject(
                "SELECT usuario_id FROM auditoria WHERE accion = 'sello.registrar_visita'", Long.class));

        // Replay idempotente del barbero: 200, mismo evento.
        MvcResult replay = postCon(sesionLeo, "/api/barbero/clientes/" + cliente.id() + "/visitas",
                jsonVisitaBarbero(corte.getId(), "visita-leo-0001"));
        assertEquals(200, estado(replay), cuerpo(replay));
        assertEquals(eventoId, numero(replay, "$.eventoId"));
        assertEquals(true, booleano(replay, "$.replay"));
        assertEquals(1, numero(replay, "$.sellosActuales"));

        // Historial del dueño: actor Leo (BARBERO) y contexto barbero Leo.
        MvcResult historial = getCon(sesionDueno, "/api/admin/clientes/" + cliente.id() + "/sellos");
        assertEquals(200, estado(historial), cuerpo(historial));
        assertEquals(1, numero(historial, "$.eventos.length()"));
        assertEquals("Leo", texto(historial, "$.eventos[0].registradoPor.nombre"));
        assertEquals("BARBERO", texto(historial, "$.eventos[0].registradoPor.rol"));
        assertEquals("Leo", texto(historial, "$.eventos[0].barberoNombre"));
        assertEquals("Corte clásico", texto(historial, "$.eventos[0].servicioNombre"));

        // Servicio inactivo → 400; tarjeta ajena/inexistente → 404 genérico.
        MvcResult inactivo = postCon(sesionLeo, "/api/barbero/clientes/" + cliente.id() + "/visitas",
                jsonVisitaBarbero(servicioInactivo.getId(), "visita-leo-0002"));
        assertEquals(400, estado(inactivo), cuerpo(inactivo));
        assertEquals(404, estado(postCon(sesionLeo, "/api/barbero/clientes/" + cliente.id() + "/visitas",
                jsonVisitaBarbero(servicioOtro.getId(), "visita-leo-0003"))));
        MvcResult noExiste = postCon(sesionLeo, "/api/barbero/tarjetas/buscar", jsonBuscar("ZZZZZZ", null));
        assertEquals(404, estado(noExiste), cuerpo(noExiste));
        assertEquals("Tarjeta no encontrada", texto(noExiste, "$.mensaje"));
        // Cliente de otro negocio → 404.
        var sesionOtro = sesionOtroDueno();
        ClienteCreado clienteOtro = crearCliente(sesionOtro, "Cliente Otra", "987000022");
        assertEquals(404, estado(postCon(sesionLeo, "/api/barbero/clientes/" + clienteOtro.id() + "/visitas",
                jsonVisitaBarbero(null, "visita-leo-0004"))));
        // Tarjeta de otro negocio → 404.
        assertEquals(404, estado(postCon(sesionLeo, "/api/barbero/tarjetas/buscar",
                jsonBuscar(null, clienteOtro.token()))));

        // Fidelidad inactiva → 409 FIDELIDAD_INACTIVA.
        fijarConfig(10, false);
        MvcResult pausa = postCon(sesionLeo, "/api/barbero/clientes/" + cliente.id() + "/visitas",
                jsonVisitaBarbero(null, "visita-leo-0005"));
        assertEquals(409, estado(pausa), cuerpo(pausa));
        assertEquals("FIDELIDAD_INACTIVA", texto(pausa, "$.codigo"));
    }

    @Test
    void permisosCruzadosDuenoBarberoYAnonimo() throws Exception {
        var sesionDueno = sesionDueno();
        ClienteCreado cliente = crearCliente(sesionDueno, "Permisos Cliente", "987000031");
        var sesionLeo = sesionLeo();

        // Sin sesión → 401 en admin y barbero (incluidos los POST con CSRF ausente).
        mockMvc.perform(get("/api/admin/clientes/" + cliente.id() + "/sellos")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/fidelidad")).andExpect(status().isUnauthorized());
        mockMvc.perform(ApiPruebaSoporte.postJson("/api/barbero/tarjetas/buscar",
                        jsonBuscar(null, cliente.token()), ApiPruebaSoporte.obtenerCsrf(mockMvc)))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(ApiPruebaSoporte.postJson("/api/barbero/clientes/" + cliente.id() + "/visitas",
                        jsonVisitaBarbero(null, "visita-anon-0001"), ApiPruebaSoporte.obtenerCsrf(mockMvc)))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(ApiPruebaSoporte.postJson("/api/admin/clientes/" + cliente.id() + "/visitas",
                        jsonVisitaAdmin(null, null, "visita-anon-0002"), ApiPruebaSoporte.obtenerCsrf(mockMvc)))
                .andExpect(status().isUnauthorized());

        // BARBERO no puede usar ningún endpoint admin de fidelidad/sellos.
        String[] rutasAdmin = {
                "/api/admin/clientes/" + cliente.id() + "/visitas",
                "/api/admin/clientes/" + cliente.id() + "/sellos",
                "/api/admin/clientes/" + cliente.id() + "/canjear",
                "/api/admin/clientes/" + cliente.id() + "/tarjeta/rotar",
                "/api/admin/tarjetas/buscar"
        };
        String[] cuerposAdmin = {
                jsonVisitaAdmin(null, null, "visita-leo-9999"),
                jsonAjuste(1, "Intento barbero"),
                "{}",
                null,
                jsonBuscar(null, cliente.token())
        };
        for (int i = 0; i < rutasAdmin.length; i++) {
            MvcResult r = postCon(sesionLeo, rutasAdmin[i], cuerposAdmin[i]);
            assertEquals(403, estado(r), rutasAdmin[i] + " → " + cuerpo(r));
            assertEquals("Acceso denegado", texto(r, "$.mensaje"));
        }
        for (String ruta : new String[] {
                "/api/admin/fidelidad",
                "/api/admin/fidelidad/tarjetas",
                "/api/admin/clientes/" + cliente.id(),
                "/api/admin/clientes/" + cliente.id() + "/sellos"}) {
            MvcResult r = getCon(sesionLeo, ruta);
            assertEquals(403, estado(r), ruta + " → " + cuerpo(r));
            assertEquals("Acceso denegado", texto(r, "$.mensaje"));
        }
        assertEquals(403, estado(putCon(sesionLeo, "/api/admin/fidelidad",
                jsonFidelidad("Hackeo", 2, "Premio", true))));
        assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM evento_sello", Integer.class));

        // El dueño no puede usar los endpoints del barbero.
        MvcResult duenoBusca = postCon(sesionDueno, "/api/barbero/tarjetas/buscar", jsonBuscar(null, cliente.token()));
        assertEquals(403, estado(duenoBusca), cuerpo(duenoBusca));
        assertEquals("Acceso denegado", texto(duenoBusca, "$.mensaje"));
        MvcResult duenoVisita = postCon(sesionDueno, "/api/barbero/clientes/" + cliente.id() + "/visitas",
                jsonVisitaBarbero(null, "visita-dueno-0001"));
        assertEquals(403, estado(duenoVisita), cuerpo(duenoVisita));
        assertEquals("Acceso denegado", texto(duenoVisita, "$.mensaje"));
        mockMvc.perform(get("/api/barbero/agenda").session(sesionDueno.sesion()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.mensaje").value("Acceso denegado"));
        assertEquals(403, estado(getCon(sesionDueno, "/api/barbero/servicios")));
        mockMvc.perform(get("/api/barbero/servicios")).andExpect(status().isUnauthorized());

        // Dueño con CSRF ausente en POST admin → 403 y sin evento.
        MvcResult sinCsrf = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/admin/clientes/" + cliente.id() + "/visitas")
                        .session(sesionDueno.sesion())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content(jsonVisitaAdmin(null, null, "visita-sin-csrf-1")))
                .andReturn();
        assertEquals(403, estado(sinCsrf));
        assertTrue(texto(sinCsrf, "$.mensaje").toLowerCase().contains("csrf"));
        assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM evento_sello", Integer.class));
    }

    @Test
    void visitasConcurrentesMismaClaveNoDuplicanSello() throws Exception {
        var sesion = sesionDueno();
        ClienteCreado cliente = crearCliente(sesion, "Cliente Concurrente", "987000041");
        ExecutorService ejecutor = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch listas = new CountDownLatch(2);
            CountDownLatch salida = new CountDownLatch(1);
            List<Future<Object>> futuros = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                futuros.add(ejecutor.submit(() -> {
                    listas.countDown();
                    salida.await(5, TimeUnit.SECONDS);
                    try {
                        return (Object) selloService.registrarVisitaAdmin(
                                UsuarioPrincipal.desde(admin),
                                cliente.id(),
                                new RegistrarVisitaRequest(null, null, "visita-doble-toque-1"));
                    } catch (Exception ex) {
                        return (Object) ex;
                    }
                }));
            }
            assertTrue(listas.await(5, TimeUnit.SECONDS));
            salida.countDown();

            List<SelloOperacionResponse> respuestas = new ArrayList<>();
            for (Future<Object> futuro : futuros) {
                Object resultado = futuro.get(20, TimeUnit.SECONDS);
                assertInstanceOf(SelloOperacionResponse.class, resultado, "resultado: " + resultado);
                respuestas.add((SelloOperacionResponse) resultado);
            }
            assertEquals(respuestas.get(0).eventoId(), respuestas.get(1).eventoId());
            assertEquals(1, respuestas.stream().filter(r -> !r.replay()).count(), "solo una crea el evento");
            assertEquals(1, respuestas.stream().filter(SelloOperacionResponse::replay).count(), "la otra es replay");
            assertTrue(respuestas.stream().allMatch(r -> r.sellosActuales() == 1));
            assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM evento_sello", Integer.class));
            assertEquals(1, jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM auditoria WHERE accion = 'sello.registrar_visita'", Integer.class));
        } finally {
            ejecutor.shutdownNow();
        }
    }
}
