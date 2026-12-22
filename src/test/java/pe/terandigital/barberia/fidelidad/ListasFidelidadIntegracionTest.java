package pe.terandigital.barberia.fidelidad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Listas del dueño (GET /api/admin/fidelidad/tarjetas): contadores y filtros premio_listo,
 * a_un_sello, inactivos y todos; criterio de inactivo (60 días desde la última actividad) y
 * que cambiar sellos_requeridos no recalcula saldos.
 */
class ListasFidelidadIntegracionTest extends FidelidadBaseIntegracionTest {

    private static final Instant HACE_70_DIAS = Instant.parse("2026-10-12T15:00:00Z");
    private static final LocalDateTime HACE_70_DIAS_UTC = LocalDateTime.ofInstant(HACE_70_DIAS, ZoneOffset.UTC);

    @Test
    void listasConContadoresFiltrosEInactividad() throws Exception {
        var sesion = sesionDueno();
        assertEquals(200, estado(putCon(sesion, "/api/admin/fidelidad",
                jsonFidelidad("Tarjeta de fidelidad", 5, "Corte gratis", true))));

        ClienteCreado ana = crearCliente(sesion, "Ana Lista", "911000001");
        ClienteCreado beto = crearCliente(sesion, "Beto Casi", "911000002");
        ClienteCreado carla = crearCliente(sesion, "Carla Uno", "911000003");
        ClienteCreado diego = crearCliente(sesion, "Diego Inactivo", "911000004");
        ClienteCreado elena = crearCliente(sesion, "Elena Activa", "911000005");

        // Ana 5/5 (premio listo), Beto 4/5 (a un sello), Carla 1/5.
        assertEquals(201, estado(postCon(sesion, "/api/admin/clientes/" + ana.id() + "/sellos",
                jsonAjuste(5, "Premio completo"))));
        assertEquals(201, estado(postCon(sesion, "/api/admin/clientes/" + beto.id() + "/sellos",
                jsonAjuste(4, "Casi premio"))));
        assertEquals(201, estado(postCon(sesion, "/api/admin/clientes/" + carla.id() + "/sellos",
                jsonAjuste(1, "Un sello"))));

        // Diego: su única actividad (alta y sello) fue hace 70 días → inactivo.
        assertEquals(201, estado(postCon(sesion, "/api/admin/clientes/" + diego.id() + "/sellos",
                jsonAjuste(1, "Sello antiguo"))));
        jdbcTemplate.update("UPDATE cliente SET creado_en = ?, actualizado_en = ? WHERE id = ?",
                HACE_70_DIAS_UTC, HACE_70_DIAS_UTC, diego.id());
        jdbcTemplate.update("UPDATE evento_sello SET creado_en = ? WHERE cliente_id = ?",
                HACE_70_DIAS_UTC, diego.id());

        // Elena: alta hace 70 días pero con un sello reciente → no inactiva.
        jdbcTemplate.update("UPDATE cliente SET creado_en = ?, actualizado_en = ? WHERE id = ?",
                HACE_70_DIAS_UTC, HACE_70_DIAS_UTC, elena.id());
        assertEquals(201, estado(postCon(sesion, "/api/admin/clientes/" + elena.id() + "/sellos",
                jsonAjuste(1, "Sello reciente"))));

        // Todos + contadores.
        MvcResult todos = getCon(sesion, "/api/admin/fidelidad/tarjetas");
        assertEquals(200, estado(todos), cuerpo(todos));
        assertEquals("todos", texto(todos, "$.filtro"));
        assertEquals(5, numero(todos, "$.contadores.todos"));
        assertEquals(1, numero(todos, "$.contadores.premioListo"));
        assertEquals(1, numero(todos, "$.contadores.aUnSello"));
        assertEquals(1, numero(todos, "$.contadores.inactivos"));
        assertEquals(5, numero(todos, "$.tarjetas.length()"));
        // Orden por nombre: Ana, Beto, Carla, Diego, Elena.
        assertEquals("Ana Lista", texto(todos, "$.tarjetas[0].nombre"));
        assertEquals("+51911000001", texto(todos, "$.tarjetas[0].telefono"));
        assertEquals(5, numero(todos, "$.tarjetas[0].sellosActuales"));
        assertEquals(5, numero(todos, "$.tarjetas[0].sellosRequeridos"));
        assertEquals("Corte gratis", texto(todos, "$.tarjetas[0].premio"));
        assertEquals(true, booleano(todos, "$.tarjetas[0].premioListo"));
        assertEquals(true, booleano(todos, "$.tarjetas[0].programaActivo"));
        assertEquals(false, booleano(todos, "$.tarjetas[0].bloqueado"));
        assertEquals(false, booleano(todos, "$.tarjetas[0].inactivo"));
        assertEquals(ana.codigo(), texto(todos, "$.tarjetas[0].tarjetaCodigo"));
        assertEquals("Beto Casi", texto(todos, "$.tarjetas[1].nombre"));
        assertEquals(4, numero(todos, "$.tarjetas[1].sellosActuales"));
        assertEquals(false, booleano(todos, "$.tarjetas[1].premioListo"));
        assertEquals("Diego Inactivo", texto(todos, "$.tarjetas[3].nombre"));
        assertEquals(true, booleano(todos, "$.tarjetas[3].inactivo"));
        assertEquals(1, numero(todos, "$.tarjetas[3].sellosActuales"));
        assertEquals("Elena Activa", texto(todos, "$.tarjetas[4].nombre"));
        assertEquals(false, booleano(todos, "$.tarjetas[4].inactivo"));

        // Filtro premio_listo → solo Ana; contadores globales intactos.
        MvcResult premio = getCon(sesion, "/api/admin/fidelidad/tarjetas?filtro=premio_listo");
        assertEquals(200, estado(premio), cuerpo(premio));
        assertEquals("premio_listo", texto(premio, "$.filtro"));
        assertEquals(1, numero(premio, "$.tarjetas.length()"));
        assertEquals("Ana Lista", texto(premio, "$.tarjetas[0].nombre"));
        assertEquals(5, numero(premio, "$.contadores.todos"));
        assertEquals(1, numero(premio, "$.contadores.premioListo"));
        assertEquals(1, numero(premio, "$.contadores.aUnSello"));
        assertEquals(1, numero(premio, "$.contadores.inactivos"));

        // Filtro a_un_sello → solo Beto (saldo == requeridos - 1).
        MvcResult unSello = getCon(sesion, "/api/admin/fidelidad/tarjetas?filtro=a_un_sello");
        assertEquals(200, estado(unSello), cuerpo(unSello));
        assertEquals(1, numero(unSello, "$.tarjetas.length()"));
        assertEquals("Beto Casi", texto(unSello, "$.tarjetas[0].nombre"));
        assertEquals(4, numero(unSello, "$.tarjetas[0].sellosActuales"));

        // Filtro inactivos → solo Diego.
        MvcResult inactivos = getCon(sesion, "/api/admin/fidelidad/tarjetas?filtro=inactivos");
        assertEquals(200, estado(inactivos), cuerpo(inactivos));
        assertEquals(1, numero(inactivos, "$.tarjetas.length()"));
        assertEquals("Diego Inactivo", texto(inactivos, "$.tarjetas[0].nombre"));
        assertEquals(true, booleano(inactivos, "$.tarjetas[0].inactivo"));

        // Filtro explícito todos.
        MvcResult todosExplicito = getCon(sesion, "/api/admin/fidelidad/tarjetas?filtro=todos");
        assertEquals("todos", texto(todosExplicito, "$.filtro"));
        assertEquals(5, numero(todosExplicito, "$.tarjetas.length()"));

        // Cambiar sellos_requeridos a 4 no recalcula saldos; solo cambia premioListo/a un sello.
        assertEquals(200, estado(putCon(sesion, "/api/admin/fidelidad",
                jsonFidelidad("Tarjeta de fidelidad", 4, "Corte gratis", true))));
        MvcResult tras = getCon(sesion, "/api/admin/fidelidad/tarjetas");
        assertEquals(5, numero(tras, "$.contadores.todos"));
        assertEquals(2, numero(tras, "$.contadores.premioListo"));
        assertEquals(0, numero(tras, "$.contadores.aUnSello"));
        assertEquals(1, numero(tras, "$.contadores.inactivos"));
        assertEquals(5, numero(tras, "$.tarjetas[0].sellosActuales"));
        assertEquals(4, numero(tras, "$.tarjetas[0].sellosRequeridos"));
        assertEquals(4, numero(tras, "$.tarjetas[1].sellosActuales"));
        assertEquals(true, booleano(tras, "$.tarjetas[1].premioListo"));
        MvcResult unSelloVacio = getCon(sesion, "/api/admin/fidelidad/tarjetas?filtro=a_un_sello");
        assertEquals(200, estado(unSelloVacio));
        assertEquals(0, numero(unSelloVacio, "$.tarjetas.length()"));
        MvcResult premioDos = getCon(sesion, "/api/admin/fidelidad/tarjetas?filtro=premio_listo");
        assertEquals(2, numero(premioDos, "$.tarjetas.length()"));

        // Filtro inválido → 400; permisos 403/401; otro negocio ve solo lo suyo.
        assertEquals(400, estado(getCon(sesion, "/api/admin/fidelidad/tarjetas?filtro=otro")));
        assertEquals(403, estado(getCon(sesionLeo(), "/api/admin/fidelidad/tarjetas")));
        mockMvc.perform(get("/api/admin/fidelidad/tarjetas"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.mensaje").value("No autenticado"));
        MvcResult ajeno = getCon(sesionOtroDueno(), "/api/admin/fidelidad/tarjetas?filtro=todos");
        assertEquals(200, estado(ajeno), cuerpo(ajeno));
        assertEquals(0, numero(ajeno, "$.contadores.todos"));
        assertEquals(0, numero(ajeno, "$.tarjetas.length()"));
    }
}
