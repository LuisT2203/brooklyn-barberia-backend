package pe.terandigital.barberia.fidelidad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.soporte.ApiPruebaSoporte;

import pe.terandigital.barberia.config.LimitesPublicos;
import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.model.Cliente;
/**
 * "Mi tarjeta" pública (GET /api/publico/tarjetas/{token}): marca, nombre corto, saldo, premio,
 * próxima cita con gestionToken, privacidad, 404 genérico, programa inactivo y límite 429.
 */
class TarjetaPublicaIntegracionTest extends FidelidadBaseIntegracionTest {

    private static String urlTarjeta(String token) {
        return "/api/publico/tarjetas/" + token;
    }

    private record Escenario(ClienteCreado cliente, long citaId) {
    }

    private Escenario prepararClienteConTarjetaYCitas() throws Exception {
        negocio.setLogoUrl("https://ejemplo.pe/logo.png");
        negocioRepository.saveAndFlush(negocio);
        var sesion = sesionDueno();
        ClienteCreado creado = crearCliente(sesion, "María García López", "987654321");
        // Cita más próxima (16:00) y otra posterior (17:00) para verificar que se muestra la primera.
        MvcResult cita1 = postCon(sesion, "/api/admin/citas", """
                {"servicioId":%d,"barberoId":%d,"clienteId":%d,"inicio":"2026-12-21T16:00"}
                """.formatted(corte.getId(), leo.getId(), creado.id()));
        assertEquals(201, estado(cita1), cuerpo(cita1));
        MvcResult cita2 = postCon(sesion, "/api/admin/citas", """
                {"servicioId":%d,"barberoId":%d,"clienteId":%d,"inicio":"2026-12-21T17:00"}
                """.formatted(corte.getId(), leo.getId(), creado.id()));
        assertEquals(201, estado(cita2), cuerpo(cita2));
        return new Escenario(creado, numero(cita1, "$.id"));
    }

    @Test
    void tarjetaValidaDevuelveMarcaNombreCortoSaldoPremioYProximaCitaSinDatosPrivados() throws Exception {
        // Otro cliente con tarjeta para comprobar que no se filtra nada suyo.
        var sesion = sesionDueno();
        ClienteCreado otro = crearCliente(sesion, "Otro Cliente Secreto", "988888888");
        Escenario e = prepararClienteConTarjetaYCitas();
        assertEquals(201, estado(postCon(sesion, "/api/admin/clientes/" + e.cliente().id() + "/sellos",
                jsonAjuste(2, "Sellos de bienvenida"))));
        String gestionToken = jdbcTemplate.queryForObject(
                "SELECT gestion_token FROM cita WHERE id = ?", String.class, e.citaId());

        MvcResult r = getPublico(urlTarjeta(e.cliente().token()));
        assertEquals(200, estado(r), cuerpo(r));
        assertEquals("brooklyn", texto(r, "$.negocio.slug"));
        assertEquals("Brooklyn Barbería 2.0", texto(r, "$.negocio.nombre"));
        assertEquals("https://ejemplo.pe/logo.png", texto(r, "$.negocio.logoUrl"));
        assertEquals("#C8FF3D", texto(r, "$.negocio.colorMarca"));
        assertEquals("+51912559429", texto(r, "$.negocio.telefono"));
        assertEquals("Tarjeta de fidelidad", texto(r, "$.tarjetaNombre"));
        assertEquals("María G.", texto(r, "$.clienteNombre"));
        assertEquals(e.cliente().codigo(), texto(r, "$.tarjetaCodigo"));
        assertEquals(2, numero(r, "$.sellosActuales"));
        assertEquals(10, numero(r, "$.sellosRequeridos"));
        assertEquals("Corte gratis", texto(r, "$.premio"));
        assertEquals(false, booleano(r, "$.premioListo"));
        assertEquals(true, booleano(r, "$.programaActivo"));
        assertEquals("2026-12-21T16:00", texto(r, "$.proximaCita.inicio"));
        assertEquals("2026-12-21T16:30", texto(r, "$.proximaCita.fin"));
        assertEquals("Corte clásico", texto(r, "$.proximaCita.servicioNombre"));
        assertEquals("Leo", texto(r, "$.proximaCita.barberoNombre"));
        assertEquals("CONFIRMADA", texto(r, "$.proximaCita.estado"));
        assertEquals(gestionToken, texto(r, "$.proximaCita.gestionToken"));

        // Privacidad: nunca teléfono del cliente, IDs internos, email ni datos de otros clientes.
        String body = cuerpo(r);
        assertFalse(body.contains("987654321"), "no debe exponer el teléfono del cliente");
        assertFalse(body.contains("+51987654321"));
        assertFalse(body.contains("María García López"), "solo nombre corto");
        assertFalse(body.contains("García"));
        assertFalse(body.contains("López"));
        assertFalse(body.contains(otro.token()));
        assertFalse(body.contains(otro.codigo()));
        assertFalse(body.contains("Otro Cliente Secreto"));
        assertFalse(body.contains("hola@brooklyn.pe"));
        assertFalse(body.contains("clienteId"));
        assertFalse(body.contains("tarjetaToken"));
        assertEquals(1, body.split("\"telefono\"", -1).length - 1, "solo el teléfono público del negocio");
        assertEquals(true, r.getResponse().getHeader("Cache-Control").contains("no-store"));
    }

    @Test
    void tokenInvalidoORotadoDevuelve404GenericoYRotarInvalidaElAnterior() throws Exception {
        Escenario e = prepararClienteConTarjetaYCitas();

        for (String token : new String[] {"no-existe", "x".repeat(43), e.cliente().token() + "x"}) {
            MvcResult r = getPublico(urlTarjeta(token));
            assertEquals(404, estado(r), "token " + token + " → " + cuerpo(r));
            assertEquals("Enlace no válido", texto(r, "$.mensaje"));
            assertFalse(cuerpo(r).contains("María"));
        }

        var sesion = sesionDueno();
        MvcResult rotada = postCon(sesion, "/api/admin/clientes/" + e.cliente().id() + "/tarjeta/rotar", null);
        assertEquals(200, estado(rotada), cuerpo(rotada));
        String nuevoToken = texto(rotada, "$.tarjetaToken");
        assertTokenValido(nuevoToken);
        assertFalse(nuevoToken.equals(e.cliente().token()));

        MvcResult viejo = getPublico(urlTarjeta(e.cliente().token()));
        assertEquals(404, estado(viejo), cuerpo(viejo));
        assertEquals("Enlace no válido", texto(viejo, "$.mensaje"));
        assertEquals(200, estado(getPublico(urlTarjeta(nuevoToken))));

        // Slug inexistente no afecta: la tarjeta va por token, no por slug.
        MvcResult nuevo = getPublico(urlTarjeta(nuevoToken));
        assertEquals("María G.", texto(nuevo, "$.clienteNombre"));
    }

    @Test
    void programaInactivoSeInformaConservandoSaldoYSinProximaCitaSiNoHay() throws Exception {
        var sesion = sesionDueno();
        ClienteCreado cliente = crearCliente(sesion, "Carlos Vela", "900123456");
        assertEquals(201, estado(postCon(sesion, "/api/admin/clientes/" + cliente.id() + "/sellos",
                jsonAjuste(4, "Sellos previos"))));
        assertEquals(200, estado(putCon(sesion, "/api/admin/fidelidad",
                jsonFidelidad("Tarjeta de fidelidad", 4, "Corte gratis", false))));

        MvcResult r = getPublico(urlTarjeta(cliente.token()));
        assertEquals(200, estado(r), cuerpo(r));
        assertEquals(false, booleano(r, "$.programaActivo"));
        assertEquals(4, numero(r, "$.sellosActuales"));
        assertEquals(4, numero(r, "$.sellosRequeridos"));
        assertEquals(true, booleano(r, "$.premioListo"));
        assertNull(ApiPruebaSoporte.jsonCrudo(r, "$.proximaCita"));
        assertEquals("Carlos V.", texto(r, "$.clienteNombre"));
    }

    @Test
    void limiteDeConsultasPorIpDevuelve429ConRetryAfter() throws Exception {
        negocio.setLogoUrl(null);
        var sesion = sesionDueno();
        ClienteCreado cliente = crearCliente(sesion, "Limite Prueba", "900777888");
        String ruta = urlTarjeta(cliente.token());
        String ip = "10.50.0.1";
        // Se llena el balde de consultas por IP (120/min) en memoria y se verifica que el endpoint lo aplique.
        for (int i = 0; i < 120; i++) {
            assertEquals(0, limiteUsoService.registrarIntento(
                    "consulta-ip", ip, 120, pe.terandigital.barberia.config.LimitesPublicos.VENTANA_CONSULTA));
        }
        MvcResult bloqueado = mockMvc.perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(ruta)
                                .with(req -> {
                                    req.setRemoteAddr(ip);
                                    return req;
                                }))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.codigo").value("DEMASIADAS_SOLICITUDES"))
                .andReturn();
        assertEquals(429, estado(bloqueado));
        assertNotNull(bloqueado.getResponse().getHeader("Retry-After"));
        assertTrue(Long.parseLong(bloqueado.getResponse().getHeader("Retry-After")) >= 1);
        // Otra IP no está bloqueada.
        assertEquals(200, estado(getPublicoDesdeIp(ruta, "10.50.0.2")));
    }
}
