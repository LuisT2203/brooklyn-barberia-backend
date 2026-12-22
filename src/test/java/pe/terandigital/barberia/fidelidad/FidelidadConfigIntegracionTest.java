package pe.terandigital.barberia.fidelidad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.model.Auditoria;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;

/**
 * Configuración de fidelidad (GET/PUT /api/admin/fidelidad): defaults, validaciones 2–20,
 * auditoría, permisos, aislamiento y que cambiar sellos_requeridos no recalcula el saldo.
 */
class FidelidadConfigIntegracionTest extends FidelidadBaseIntegracionTest {

    @Test
    void obtenerActualizarValidaYAuditaLaConfiguracion() throws Exception {
        var sesion = sesionDueno();

        // GET inicial: crea la configuración por defecto si no existe.
        MvcResult inicial = getCon(sesion, "/api/admin/fidelidad");
        assertEquals(200, estado(inicial), cuerpo(inicial));
        assertEquals("Tarjeta de fidelidad", texto(inicial, "$.nombre"));
        assertEquals(10, numero(inicial, "$.sellosRequeridos"));
        assertEquals("Corte gratis", texto(inicial, "$.premio"));
        assertEquals(true, booleano(inicial, "$.activa"));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM tarjeta_fidelidad WHERE negocio_id = ?", Integer.class, negocio.getId()));

        // PUT válido: recorta espacios, persiste y audita en la misma transacción.
        MvcResult actualizado = putCon(sesion, "/api/admin/fidelidad",
                jsonFidelidad("  Tarjeta   Brooklyn ", 8, "  Corte + barba gratis ", false));
        assertEquals(200, estado(actualizado), cuerpo(actualizado));
        assertEquals("Tarjeta Brooklyn", texto(actualizado, "$.nombre"));
        assertEquals(8, numero(actualizado, "$.sellosRequeridos"));
        assertEquals("Corte + barba gratis", texto(actualizado, "$.premio"));
        assertEquals(false, booleano(actualizado, "$.activa"));

        MvcResult releido = getCon(sesion, "/api/admin/fidelidad");
        assertEquals("Tarjeta Brooklyn", texto(releido, "$.nombre"));
        assertEquals(8, numero(releido, "$.sellosRequeridos"));
        assertEquals("Corte + barba gratis", texto(releido, "$.premio"));
        assertEquals(false, booleano(releido, "$.activa"));

        Auditoria auditoria = auditoriaRepository
                .findByNegocioIdOrderByCreadoEnAscIdAsc(negocio.getId()).stream()
                .filter(a -> a.getAccion().equals("fidelidad.configurar"))
                .findFirst().orElseThrow();
        assertEquals("tarjeta_fidelidad", auditoria.getEntidad());
        assertEquals(admin.getId(), jdbcTemplate.queryForObject(
                "SELECT usuario_id FROM auditoria WHERE id = ?", Long.class, auditoria.getId()));
        String datos = auditoria.getDatosJson().replaceAll("\\s+", "");
        assertTrue(datos.contains("\"sellosRequeridos\":8"), datos);
        assertTrue(datos.contains("\"sellosRequeridosAnterior\":10"), datos);
        assertTrue(datos.contains("\"activa\":false"), datos);
        assertFalse(datos.toLowerCase().contains("token"));

        // Validaciones: sellos fuera de 2–20, nombre/premio vacíos o largos, activa nulo.
        String[] invalidos = {
                jsonFidelidad("Tarjeta", 1, "Premio", true),
                jsonFidelidad("Tarjeta", 21, "Premio", true),
                jsonFidelidad("Tarjeta", null, "Premio", true),
                jsonFidelidad("   ", 10, "Premio", true),
                jsonFidelidad("x".repeat(121), 10, "Premio", true),
                jsonFidelidad("Tarjeta", 10, "   ", true),
                jsonFidelidad("Tarjeta", 10, "x".repeat(161), true),
                jsonFidelidad("Tarjeta", 10, "Premio", null),
                "{}"
        };
        for (String body : invalidos) {
            MvcResult malo = putCon(sesion, "/api/admin/fidelidad", body);
            assertEquals(400, estado(malo), "body: " + body + " → " + cuerpo(malo));
        }
        MvcResult jsonMalo = putCon(sesion, "/api/admin/fidelidad", "{");
        assertEquals(400, estado(jsonMalo));
        assertEquals("Solicitud inválida", texto(jsonMalo, "$.mensaje"));

        // Nada cambió tras los intentos inválidos y no se agregó auditoría.
        MvcResult tras = getCon(sesion, "/api/admin/fidelidad");
        assertEquals("Tarjeta Brooklyn", texto(tras, "$.nombre"));
        assertEquals(8, numero(tras, "$.sellosRequeridos"));
        assertEquals(false, booleano(tras, "$.activa"));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auditoria WHERE accion = 'fidelidad.configurar'", Integer.class));
    }

    @Test
    void cambiarUmbralNoRecalculaSaldoYPremioListoSeCalculaConSaldo() throws Exception {
        var sesion = sesionDueno();
        ClienteCreado cliente = crearCliente(sesion, "Ana Saldo", "911000111");
        assertEquals(201, estado(postCon(sesion, "/api/admin/clientes/" + cliente.id() + "/sellos",
                jsonAjuste(3, "Tres sellos iniciales"))));

        // Bajar el umbral a 2: el saldo sigue siendo 3 (no se recalcula) y el premio queda listo.
        assertEquals(200, estado(putCon(sesion, "/api/admin/fidelidad",
                jsonFidelidad("Tarjeta de fidelidad", 2, "Corte gratis", true))));
        MvcResult detalle = getCon(sesion, "/api/admin/clientes/" + cliente.id());
        assertEquals(3, numero(detalle, "$.sellosActuales"));
        assertEquals(2, numero(detalle, "$.sellosRequeridos"));
        assertEquals(true, booleano(detalle, "$.premioListo"));
        assertEquals(3, jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(delta), 0) FROM evento_sello WHERE cliente_id = ?", Integer.class, cliente.id()));

        // Subir el umbral a 20: el saldo sigue en 3 y el premio deja de estar listo.
        assertEquals(200, estado(putCon(sesion, "/api/admin/fidelidad",
                jsonFidelidad("Tarjeta de fidelidad", 20, "Corte gratis", true))));
        MvcResult detalle2 = getCon(sesion, "/api/admin/clientes/" + cliente.id());
        assertEquals(3, numero(detalle2, "$.sellosActuales"));
        assertEquals(20, numero(detalle2, "$.sellosRequeridos"));
        assertEquals(false, booleano(detalle2, "$.premioListo"));
        MvcResult historial = getCon(sesion, "/api/admin/clientes/" + cliente.id() + "/sellos");
        assertEquals(3, numero(historial, "$.sellosActuales"));
        assertEquals(20, numero(historial, "$.sellosRequeridos"));
        assertEquals(false, booleano(historial, "$.premioListo"));
        assertEquals(1, numero(historial, "$.eventos.length()"), "el historial no se altera al cambiar el umbral");
        assertEquals(3, numero(historial, "$.eventos[0].delta"));
    }

    @Test
    void permisosYAislamientoDeLaConfiguracion() throws Exception {
        // Sin sesión → 401.
        mockMvc.perform(get("/api/admin/fidelidad")).andExpect(status().isUnauthorized());
        mockMvc.perform(ApiPruebaSoporte.putJson("/api/admin/fidelidad",
                        jsonFidelidad("X", 10, "Y", true), ApiPruebaSoporte.obtenerCsrf(mockMvc)))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/fidelidad/tarjetas")).andExpect(status().isUnauthorized());

        // BARBERO → 403 en todo /api/admin/fidelidad.
        var sesionLeo = sesionLeo();
        mockMvc.perform(get("/api/admin/fidelidad").session(sesionLeo.sesion()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.mensaje").value("Acceso denegado"));
        MvcResult putBarbero = putCon(sesionLeo, "/api/admin/fidelidad",
                jsonFidelidad("Hackeo", 10, "Premio", true));
        assertEquals(403, estado(putBarbero), cuerpo(putBarbero));
        assertEquals("Acceso denegado", texto(putBarbero, "$.mensaje"));
        assertEquals(403, estado(getCon(sesionLeo, "/api/admin/fidelidad/tarjetas")));
        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM tarjeta_fidelidad WHERE negocio_id = ?", Integer.class, negocio.getId()));

        // Dueño de Brooklyn configura; el dueño de otro negocio solo ve/edita su propia configuración.
        var sesionDueno = sesionDueno();
        assertEquals(200, estado(putCon(sesionDueno, "/api/admin/fidelidad",
                jsonFidelidad("Tarjeta Brooklyn", 7, "Premio Brooklyn", true))));
        var sesionOtro = sesionOtroDueno();
        MvcResult configOtro = getCon(sesionOtro, "/api/admin/fidelidad");
        assertEquals(200, estado(configOtro), cuerpo(configOtro));
        assertEquals("Tarjeta de fidelidad", texto(configOtro, "$.nombre"));
        assertEquals(10, numero(configOtro, "$.sellosRequeridos"));
        assertEquals(200, estado(putCon(sesionOtro, "/api/admin/fidelidad",
                jsonFidelidad("Tarjeta Otra", 4, "Premio Otra", true))));

        MvcResult configBrooklyn = getCon(sesionDueno, "/api/admin/fidelidad");
        assertEquals("Tarjeta Brooklyn", texto(configBrooklyn, "$.nombre"));
        assertEquals(7, numero(configBrooklyn, "$.sellosRequeridos"));
        assertEquals("Premio Brooklyn", texto(configBrooklyn, "$.premio"));
        MvcResult configOtraReleida = getCon(sesionOtro, "/api/admin/fidelidad");
        assertEquals("Tarjeta Otra", texto(configOtraReleida, "$.nombre"));
        assertEquals(4, numero(configOtraReleida, "$.sellosRequeridos"));

        // PUT del dueño sin CSRF → 403 y no cambia nada.
        MvcResult sinCsrf = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .put("/api/admin/fidelidad")
                        .session(sesionDueno.sesion())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content(jsonFidelidad("Sin CSRF", 10, "X", true)))
                .andReturn();
        assertEquals(403, estado(sinCsrf), cuerpo(sinCsrf));
        assertEquals("Tarjeta Brooklyn", texto(getCon(sesionDueno, "/api/admin/fidelidad"), "$.nombre"));

        // Catálogo público: expone la configuración de fidelidad vigente sin datos internos.
        MvcResult catalogo = getPublico("/api/publico/b/brooklyn/catalogo");
        assertEquals(200, estado(catalogo), cuerpo(catalogo));
        assertEquals("Tarjeta Brooklyn", texto(catalogo, "$.fidelidad.nombre"));
        assertEquals(7, numero(catalogo, "$.fidelidad.sellosRequeridos"));
        assertEquals("Premio Brooklyn", texto(catalogo, "$.fidelidad.premio"));
        assertEquals(true, booleano(catalogo, "$.fidelidad.activa"));
        String cuerpoCatalogo = cuerpo(catalogo);
        assertFalse(cuerpoCatalogo.contains("tarjetaToken"));
        assertFalse(cuerpoCatalogo.contains("sellosActuales"));
        assertEquals(200, estado(putCon(sesionDueno, "/api/admin/fidelidad",
                jsonFidelidad("Tarjeta Brooklyn", 7, "Premio Brooklyn", false))));
        MvcResult catalogoPausa = getPublico("/api/publico/b/brooklyn/catalogo");
        assertEquals(false, booleano(catalogoPausa, "$.fidelidad.activa"));
        assertEquals("Tarjeta Brooklyn", texto(catalogoPausa, "$.fidelidad.nombre"));
        assertEquals(200, estado(putCon(sesionDueno, "/api/admin/fidelidad",
                jsonFidelidad("Tarjeta Brooklyn", 7, "Premio Brooklyn", true))));

        // Auditorías de configuración: solo las ediciones válidas (Brooklyn: 3, Otra: 1).
        assertEquals(3, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auditoria WHERE accion = 'fidelidad.configurar' AND negocio_id = ?",
                Integer.class, negocio.getId()));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auditoria WHERE accion = 'fidelidad.configurar' AND negocio_id = ?",
                Integer.class, otroNegocio.getId()));
        assertEquals(3, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auditoria WHERE accion = 'fidelidad.configurar' AND negocio_id = ? AND usuario_id = ?",
                Integer.class, negocio.getId(), admin.getId()));
        assertTrue(ApiPruebaSoporte.cuerpo(configBrooklyn).contains("Tarjeta Brooklyn"));
    }
}
