package pe.terandigital.barberia.fidelidad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.soporte.ApiPruebaSoporte;

import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.model.Cliente;
/**
 * Rotación de acceso de la tarjeta (invalida token y código anteriores, audita sin guardar
 * credenciales) y búsqueda por staff: dueño (ficha completa por token o código) y barbero
 * (DTO acotado sin teléfono/token/código/historial), con aislamiento entre negocios.
 */
class RotarYBuscarTarjetaIntegracionTest extends FidelidadBaseIntegracionTest {

    @Test
    void rotarInvalidaTokenYCodigoAnterioresYAuditaSinGuardarCredenciales() throws Exception {
        var sesion = sesionDueno();
        ClienteCreado cliente = crearCliente(sesion, "Rotar Cliente", "987000081");
        String viejoToken = cliente.token();
        String viejoCodigo = cliente.codigo();

        MvcResult rotada = postCon(sesion, "/api/admin/clientes/" + cliente.id() + "/tarjeta/rotar", null);
        assertEquals(200, estado(rotada), cuerpo(rotada));
        String nuevoToken = texto(rotada, "$.tarjetaToken");
        String nuevoCodigo = texto(rotada, "$.tarjetaCodigo");
        assertTokenValido(nuevoToken);
        assertCodigoValido(nuevoCodigo);
        assertFalse(nuevoToken.equals(viejoToken));
        assertFalse(nuevoCodigo.equals(viejoCodigo));
        assertEquals(nuevoToken, jdbcTemplate.queryForObject(
                "SELECT tarjeta_token FROM cliente WHERE id = ?", String.class, cliente.id()));
        assertEquals(nuevoCodigo, jdbcTemplate.queryForObject(
                "SELECT tarjeta_codigo FROM cliente WHERE id = ?", String.class, cliente.id()));

        // Ficha del dueño actualizada.
        MvcResult detalle = getCon(sesion, "/api/admin/clientes/" + cliente.id());
        assertEquals(nuevoToken, texto(detalle, "$.tarjetaToken"));
        assertEquals(nuevoCodigo, texto(detalle, "$.tarjetaCodigo"));

        // Link viejo → 404 público; link nuevo → 200.
        MvcResult publicoViejo = getPublico("/api/publico/tarjetas/" + viejoToken);
        assertEquals(404, estado(publicoViejo), cuerpo(publicoViejo));
        assertEquals("Enlace no válido", texto(publicoViejo, "$.mensaje"));
        MvcResult publicoNuevo = getPublico("/api/publico/tarjetas/" + nuevoToken);
        assertEquals(200, estado(publicoNuevo), cuerpo(publicoNuevo));
        assertEquals("Rotar C.", texto(publicoNuevo, "$.clienteNombre"));
        assertEquals(nuevoCodigo, texto(publicoNuevo, "$.tarjetaCodigo"));

        // Búsqueda staff: token y código viejos ya no existen; los nuevos sí.
        assertEquals(404, estado(postCon(sesion, "/api/admin/tarjetas/buscar", jsonBuscar(null, viejoToken))));
        MvcResult codigoViejo = postCon(sesion, "/api/admin/tarjetas/buscar", jsonBuscar(viejoCodigo, null));
        assertEquals(404, estado(codigoViejo), cuerpo(codigoViejo));
        assertEquals("Tarjeta no encontrada", texto(codigoViejo, "$.mensaje"));
        MvcResult porToken = postCon(sesion, "/api/admin/tarjetas/buscar", jsonBuscar(null, nuevoToken));
        assertEquals(200, estado(porToken), cuerpo(porToken));
        assertEquals(cliente.id(), numero(porToken, "$.clienteId"));
        MvcResult porCodigo = postCon(sesion, "/api/admin/tarjetas/buscar",
                jsonBuscar("  " + nuevoCodigo.toLowerCase() + " ", null));
        assertEquals(200, estado(porCodigo), cuerpo(porCodigo));
        assertEquals(cliente.id(), numero(porCodigo, "$.clienteId"));

        // Auditoría tarjeta.rotar con actor dueño y sin tokens/códigos en datos_json.
        String datos = jdbcTemplate.queryForObject(
                "SELECT datos_json FROM auditoria WHERE accion = 'tarjeta.rotar' AND entidad = 'cliente' AND entidad_id = ?",
                String.class, cliente.id()).replaceAll("\\s+", "");
        assertEquals(admin.getId(), jdbcTemplate.queryForObject(
                "SELECT usuario_id FROM auditoria WHERE accion = 'tarjeta.rotar' AND entidad_id = ?",
                Long.class, cliente.id()));
        for (String prohibido : new String[] {viejoToken, nuevoToken, viejoCodigo, nuevoCodigo}) {
            assertFalse(datos.contains(prohibido), "auditoría de rotar no debe guardar credenciales");
        }
        assertTrue(datos.contains("\"clienteId\":" + cliente.id()));

        // Permisos: barbero 403, anónimo 401, dueño de otro negocio 404.
        var sesionLeo = sesionLeo();
        MvcResult barbero = postCon(sesionLeo, "/api/admin/clientes/" + cliente.id() + "/tarjeta/rotar", null);
        assertEquals(403, estado(barbero), cuerpo(barbero));
        assertEquals("Acceso denegado", texto(barbero, "$.mensaje"));
        mockMvc.perform(ApiPruebaSoporte.conCsrf(
                        post("/api/admin/clientes/" + cliente.id() + "/tarjeta/rotar"),
                        ApiPruebaSoporte.obtenerCsrf(mockMvc)))
                .andExpect(status().isUnauthorized());
        var sesionOtro = sesionOtroDueno();
        MvcResult ajeno = postCon(sesionOtro, "/api/admin/clientes/" + cliente.id() + "/tarjeta/rotar", null);
        assertEquals(404, estado(ajeno), cuerpo(ajeno));
        assertEquals("Cliente no encontrado", texto(ajeno, "$.mensaje"));
        // El token nuevo sigue vigente tras los intentos rechazados.
        assertEquals(200, estado(getPublico("/api/publico/tarjetas/" + nuevoToken)));
    }

    @Test
    @SuppressWarnings("unchecked")
    void buscarAdminYBarberoDtoAcotadoAislamientoYValidaciones() throws Exception {
        var sesion = sesionDueno();
        ClienteCreado cliente = crearCliente(sesion, "María García López", "987000082");
        assertEquals(201, estado(postCon(sesion, "/api/admin/clientes/" + cliente.id() + "/sellos",
                jsonAjuste(1, "Un sello"))));

        // Dueño por token: ficha completa.
        MvcResult adminToken = postCon(sesion, "/api/admin/tarjetas/buscar", jsonBuscar(null, cliente.token()));
        assertEquals(200, estado(adminToken), cuerpo(adminToken));
        assertEquals(cliente.id(), numero(adminToken, "$.clienteId"));
        assertEquals("María García López", texto(adminToken, "$.nombre"));
        assertEquals("+51987000082", texto(adminToken, "$.telefono"));
        assertEquals(false, booleano(adminToken, "$.bloqueado"));
        assertEquals(cliente.token(), texto(adminToken, "$.tarjetaToken"));
        assertEquals(cliente.codigo(), texto(adminToken, "$.tarjetaCodigo"));
        assertEquals(1, numero(adminToken, "$.sellosActuales"));
        assertEquals(10, numero(adminToken, "$.sellosRequeridos"));
        assertEquals("Corte gratis", texto(adminToken, "$.premio"));
        assertEquals(false, booleano(adminToken, "$.premioListo"));
        assertEquals(true, booleano(adminToken, "$.programaActivo"));
        // Dueño por código (minúsculas + espacios).
        MvcResult adminCodigo = postCon(sesion, "/api/admin/tarjetas/buscar",
                jsonBuscar("  " + cliente.codigo().toLowerCase() + " ", null));
        assertEquals(200, estado(adminCodigo), cuerpo(adminCodigo));
        assertEquals(cliente.id(), numero(adminCodigo, "$.clienteId"));

        // Barbero por token: DTO acotado con exactamente los campos permitidos.
        var sesionLeo = sesionLeo();
        MvcResult barberoToken = postCon(sesionLeo, "/api/barbero/tarjetas/buscar", jsonBuscar(null, cliente.token()));
        assertEquals(200, estado(barberoToken), cuerpo(barberoToken));
        Map<String, Object> mapa = ApiPruebaSoporte.jsonCrudo(barberoToken, "$");
        assertEquals(Set.of("clienteId", "nombre", "sellosActuales", "sellosRequeridos",
                "premio", "premioListo", "programaActivo"), mapa.keySet());
        assertEquals(cliente.id(), numero(barberoToken, "$.clienteId"));
        assertEquals("María García López", texto(barberoToken, "$.nombre"));
        assertEquals(1, numero(barberoToken, "$.sellosActuales"));
        assertEquals(10, numero(barberoToken, "$.sellosRequeridos"));
        assertEquals("Corte gratis", texto(barberoToken, "$.premio"));
        assertEquals(false, booleano(barberoToken, "$.premioListo"));
        assertEquals(true, booleano(barberoToken, "$.programaActivo"));
        String cuerpoBarbero = cuerpo(barberoToken);
        for (String prohibido : new String[] {"987000082", cliente.token(), cliente.codigo(), "telefono", "notas"}) {
            assertFalse(cuerpoBarbero.contains(prohibido), "DTO barbero no debe incluir " + prohibido);
        }
        MvcResult barberoCodigo = postCon(sesionLeo, "/api/barbero/tarjetas/buscar",
                jsonBuscar("  " + cliente.codigo().toLowerCase() + " ", null));
        assertEquals(200, estado(barberoCodigo), cuerpo(barberoCodigo));
        Map<String, Object> mapaCodigo = ApiPruebaSoporte.jsonCrudo(barberoCodigo, "$");
        assertEquals(Set.of("clienteId", "nombre", "sellosActuales", "sellosRequeridos",
                "premio", "premioListo", "programaActivo"), mapaCodigo.keySet());
        assertEquals(cliente.id(), numero(barberoCodigo, "$.clienteId"));

        // Validaciones: exactamente uno de código o token; desconocidos → 404 genérico.
        for (String body : new String[] {
                "{}", jsonBuscar(null, null), jsonBuscar("   ", " "), jsonBuscar(cliente.codigo(), cliente.token())}) {
            MvcResult maloAdmin = postCon(sesion, "/api/admin/tarjetas/buscar", body);
            assertEquals(400, estado(maloAdmin), "admin body " + body + " → " + cuerpo(maloAdmin));
            MvcResult maloBarbero = postCon(sesionLeo, "/api/barbero/tarjetas/buscar", body);
            assertEquals(400, estado(maloBarbero), "barbero body " + body + " → " + cuerpo(maloBarbero));
        }
        for (String body : new String[] {
                jsonBuscar(null, "no-existe"), jsonBuscar("ZZZZZZ", null), jsonBuscar(null, "x".repeat(43))}) {
            MvcResult noAdmin = postCon(sesion, "/api/admin/tarjetas/buscar", body);
            assertEquals(404, estado(noAdmin), "admin " + body + " → " + cuerpo(noAdmin));
            assertEquals("Tarjeta no encontrada", texto(noAdmin, "$.mensaje"));
            MvcResult noBarbero = postCon(sesionLeo, "/api/barbero/tarjetas/buscar", body);
            assertEquals(404, estado(noBarbero), "barbero " + body + " → " + cuerpo(noBarbero));
            assertEquals("Tarjeta no encontrada", texto(noBarbero, "$.mensaje"));
        }

        // Aislamiento entre negocios: la tarjeta de "otra" no se encuentra desde Brooklyn.
        var sesionOtro = sesionOtroDueno();
        ClienteCreado ajeno = crearCliente(sesionOtro, "Cliente Otra", "987000083");
        assertEquals(404, estado(postCon(sesion, "/api/admin/tarjetas/buscar", jsonBuscar(null, ajeno.token()))));
        assertEquals(404, estado(postCon(sesion, "/api/admin/tarjetas/buscar", jsonBuscar(ajeno.codigo(), null))));
        assertEquals(404, estado(postCon(sesionLeo, "/api/barbero/tarjetas/buscar", jsonBuscar(null, ajeno.token()))));
        assertEquals(404, estado(postCon(sesionLeo, "/api/barbero/tarjetas/buscar", jsonBuscar(ajeno.codigo(), null))));
        assertEquals(404, estado(postCon(sesionOtro, "/api/admin/tarjetas/buscar", jsonBuscar(null, cliente.token()))));
        // El dueño de "otra" sí encuentra la suya.
        assertEquals(200, estado(postCon(sesionOtro, "/api/admin/tarjetas/buscar", jsonBuscar(null, ajeno.token()))));

        // Permisos cruzados y anónimos.
        assertEquals(403, estado(postCon(sesion, "/api/barbero/tarjetas/buscar", jsonBuscar(null, cliente.token()))));
        assertEquals(403, estado(postCon(sesionLeo, "/api/admin/tarjetas/buscar", jsonBuscar(null, cliente.token()))));
        org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder sinSesionAdmin =
                ApiPruebaSoporte.postJson("/api/admin/tarjetas/buscar",
                        jsonBuscar(null, cliente.token()), ApiPruebaSoporte.obtenerCsrf(mockMvc));
        mockMvc.perform(sinSesionAdmin).andExpect(status().isUnauthorized());
        org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder sinSesionBarbero =
                ApiPruebaSoporte.postJson("/api/barbero/tarjetas/buscar",
                        jsonBuscar(null, cliente.token()), ApiPruebaSoporte.obtenerCsrf(mockMvc));
        mockMvc.perform(sinSesionBarbero).andExpect(status().isUnauthorized());
    }
}
