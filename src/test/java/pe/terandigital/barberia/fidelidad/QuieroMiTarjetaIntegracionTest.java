package pe.terandigital.barberia.fidelidad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import java.time.LocalDateTime;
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

import pe.terandigital.barberia.model.Auditoria;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;

import pe.terandigital.barberia.dto.QuieroMiTarjetaRequest;
import pe.terandigital.barberia.dto.QuieroMiTarjetaResponse;
import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.service.TarjetaPublicaService;
/**
 * "Quiero mi tarjeta" (POST /api/publico/b/{slug}/tarjeta): alta con consentimiento, mensaje
 * genérico para teléfono existente/bloqueado, validaciones, fidelidad inactiva, límites por IP
 * y teléfono, y carrera de dos altas simultáneas del mismo teléfono.
 */
class QuieroMiTarjetaIntegracionTest extends FidelidadBaseIntegracionTest {

    private static final String RUTA = "/api/publico/b/brooklyn/tarjeta";

    @Autowired
    private TarjetaPublicaService tarjetaPublicaService;

    @Test
    void telefonoNuevoCreaClienteConConsentimientoTarjetaYAuditoria() throws Exception {
        MvcResult r = postPublicoDesdeIp(RUTA,
                jsonQuieroTarjeta("  Lucía   Ríos ", "987 654 321", true), "10.0.0.1");
        assertEquals(201, estado(r), cuerpo(r));
        String token = texto(r, "$.tarjetaToken");
        assertTokenValido(token);
        assertNotNull(texto(r, "$.mensaje"));
        assertFalse(texto(r, "$.mensaje").isBlank());

        Long clienteId = jdbcTemplate.queryForObject(
                "SELECT id FROM cliente WHERE telefono_e164 = '+51987654321'", Long.class);
        assertEquals("Lucía Ríos", jdbcTemplate.queryForObject(
                "SELECT nombre FROM cliente WHERE id = ?", String.class, clienteId));
        assertEquals(LocalDateTime.of(2026, 12, 21, 15, 10), jdbcTemplate.queryForObject(
                "SELECT acepta_datos_en FROM cliente WHERE id = ?", LocalDateTime.class, clienteId));
        String codigo = jdbcTemplate.queryForObject(
                "SELECT tarjeta_codigo FROM cliente WHERE id = ?", String.class, clienteId);
        assertCodigoValido(codigo);
        assertEquals(token, jdbcTemplate.queryForObject(
                "SELECT tarjeta_token FROM cliente WHERE id = ?", String.class, clienteId));

        // Auditoría pública con usuario NULL y sin credenciales ni teléfono en datos_json.
        List<Auditoria> auditorias = auditoriaRepository
                .findByNegocioIdAndEntidadAndEntidadIdOrderByCreadoEnAscIdAsc(negocio.getId(), "cliente", clienteId);
        assertEquals(1, auditorias.size());
        assertEquals("tarjeta.crear_publica", auditorias.get(0).getAccion());
        assertNull(jdbcTemplate.queryForObject(
                "SELECT usuario_id FROM auditoria WHERE id = ?", Long.class, auditorias.get(0).getId()));
        String datos = auditorias.get(0).getDatosJson();
        assertFalse(datos.contains(token), "la auditoría no guarda el token");
        assertFalse(datos.contains(codigo), "la auditoría no guarda el código");
        assertFalse(datos.contains("987654321"), "la auditoría no guarda el teléfono");
        assertTrue(datos.contains("QUIERO_MI_TARJETA"));

        // La tarjeta recién creada abre en la página pública.
        MvcResult tarjeta = getPublico("/api/publico/tarjetas/" + token);
        assertEquals(200, estado(tarjeta), cuerpo(tarjeta));
        assertEquals("Lucía R.", texto(tarjeta, "$.clienteNombre"));
        assertEquals(0, numero(tarjeta, "$.sellosActuales"));
        assertEquals(10, numero(tarjeta, "$.sellosRequeridos"));
        assertEquals(codigo, texto(tarjeta, "$.tarjetaCodigo"));
    }

    @Test
    void telefonoExistenteOBloqueadoRespondeGenericoSinDatosYRespetaLimitePorTelefono() throws Exception {
        var sesion = sesionDueno();
        ClienteCreado existente = crearCliente(sesion, "Ana Torres", "911111111");
        long auditoriasAntes = auditoriaRepository.count();
        String generico = TarjetaPublicaService.MENSAJE_GENERICO;

        MvcResult r1 = postPublicoDesdeIp(RUTA,
                jsonQuieroTarjeta("Otra Persona", "911111111", true), "10.0.1.1");
        assertEquals(200, estado(r1), cuerpo(r1));
        assertNull(ApiPruebaSoporte.jsonCrudo(r1, "$.tarjetaToken"));
        assertEquals(generico, texto(r1, "$.mensaje"));
        for (String prohibido : new String[] {"Ana", existente.token(), existente.codigo(), "911111111", "911 111 111"}) {
            assertFalse(cuerpo(r1).contains(prohibido), "respuesta genérica no debe contener " + prohibido);
        }
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM cliente WHERE telefono_e164 = '+51911111111'", Integer.class));
        assertEquals(auditoriasAntes, auditoriaRepository.count());

        // Cliente bloqueado: exactamente el mismo mensaje genérico.
        assertEquals(200, estado(postCon(sesion, "/api/admin/clientes/" + existente.id() + "/bloquear", null)));
        MvcResult r2 = postPublicoDesdeIp(RUTA,
                jsonQuieroTarjeta("Ana Torres", "+51911111111", true), "10.0.1.2");
        assertEquals(200, estado(r2), cuerpo(r2));
        assertNull(ApiPruebaSoporte.jsonCrudo(r2, "$.tarjetaToken"));
        assertEquals(generico, texto(r2, "$.mensaje"));
        assertFalse(cuerpo(r2).contains(existente.token()));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM cliente WHERE telefono_e164 = '+51911111111'", Integer.class));

        // 3er intento del mismo teléfono (otra IP) sigue permitido; el 4to → 429 por teléfono.
        MvcResult r3 = postPublicoDesdeIp(RUTA,
                jsonQuieroTarjeta("Ana Torres", "911111111", true), "10.0.1.3");
        assertEquals(200, estado(r3));
        MvcResult r4 = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post(RUTA)
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content(jsonQuieroTarjeta("Ana Torres", "911111111", true))
                        .with(req -> {
                            req.setRemoteAddr("10.0.1.4");
                            return req;
                        }))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.codigo").value("DEMASIADAS_SOLICITUDES"))
                .andReturn();
        assertEquals(429, estado(r4));
        assertTrue(texto(r4, "$.mensaje").contains("número"));
    }

    @Test
    void validaDatosFidelidadInactivaYLimitePorIp() throws Exception {
        // Consentimiento obligatorio, teléfono inválido, nombre vacío o largo, body inválido → 400.
        String[] invalidos = {
                jsonQuieroTarjeta("Nuevo Cliente", "900000001", false),
                jsonQuieroTarjeta("Nuevo Cliente", "900000001", null),
                jsonQuieroTarjeta("Nuevo Cliente", "123456789", true),
                jsonQuieroTarjeta("Nuevo Cliente", "9000000", true),
                jsonQuieroTarjeta("   ", "900000001", true),
                jsonQuieroTarjeta("x".repeat(121), "900000001", true),
                "{}"
        };
        int i = 0;
        for (String body : invalidos) {
            MvcResult malo = postPublicoDesdeIp(RUTA, body, "10.1.0." + (++i));
            assertEquals(400, estado(malo), "body: " + body + " → " + cuerpo(malo));
        }
        MvcResult jsonMalo = postPublicoDesdeIp(RUTA, "{", "10.1.0.50");
        assertEquals(400, estado(jsonMalo));
        assertEquals("Solicitud inválida", texto(jsonMalo, "$.mensaje"));
        assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM cliente", Integer.class));

        // Slug inexistente → 404.
        MvcResult slugMalo = postPublicoDesdeIp("/api/publico/b/no-existe/tarjeta",
                jsonQuieroTarjeta("Nuevo Cliente", "900000001", true), "10.1.0.51");
        assertEquals(404, estado(slugMalo), cuerpo(slugMalo));
        assertEquals("Negocio no encontrado", texto(slugMalo, "$.mensaje"));

        // Programa inactivo → 409 FIDELIDAD_INACTIVA sin crear cliente.
        fijarConfig(10, false);
        MvcResult inactiva = postPublicoDesdeIp(RUTA,
                jsonQuieroTarjeta("Cliente Pausa", "900000002", true), "10.1.0.52");
        assertEquals(409, estado(inactiva), cuerpo(inactiva));
        assertEquals("FIDELIDAD_INACTIVA", texto(inactiva, "$.codigo"));
        assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM cliente", Integer.class));

        // Reactivar y agotar el límite por IP: 10 creaciones/hora por IP, la 11ª → 429.
        fijarConfig(10, true);
        String ip = "10.2.0.1";
        for (int n = 0; n < 10; n++) {
            MvcResult ok = postPublicoDesdeIp(RUTA,
                    jsonQuieroTarjeta("Cliente " + n, "90010000" + n, true), ip);
            assertEquals(201, estado(ok), "alta " + n + ": " + cuerpo(ok));
        }
        assertEquals(10, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM cliente", Integer.class));
        MvcResult bloqueada = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post(RUTA)
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content(jsonQuieroTarjeta("Cliente 11", "900100099", true))
                        .with(req -> {
                            req.setRemoteAddr(ip);
                            return req;
                        }))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.codigo").value("DEMASIADAS_SOLICITUDES"))
                .andReturn();
        assertEquals(429, estado(bloqueada));
        assertEquals(10, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM cliente", Integer.class));
        // Otra IP con teléfono nuevo sigue permitido.
        MvcResult otraIp = postPublicoDesdeIp(RUTA,
                jsonQuieroTarjeta("Cliente Otra IP", "900100098", true), "10.2.0.2");
        assertEquals(201, estado(otraIp), cuerpo(otraIp));
    }

    @Test
    void carreraDeDosAltasSimultaneasDelMismoTelefonoCreaUnSoloCliente() throws Exception {
        ExecutorService ejecutor = Executors.newFixedThreadPool(2);
        try {
            for (int ronda = 0; ronda < 2; ronda++) {
                final int r = ronda;
                final String telefono = "90020000" + ronda;
                CountDownLatch listas = new CountDownLatch(2);
                CountDownLatch salida = new CountDownLatch(1);
                List<Future<Object>> futuros = new ArrayList<>();
                for (int i = 0; i < 2; i++) {
                    final int n = i;
                    futuros.add(ejecutor.submit(() -> {
                        listas.countDown();
                        salida.await(5, TimeUnit.SECONDS);
                        try {
                            return (Object) tarjetaPublicaService.crearDesdePaginaPublica(
                                    "brooklyn",
                                    new QuieroMiTarjetaRequest("Cliente Carrera " + r + "-" + n, telefono, true),
                                    "10.9." + r + "." + n);
                        } catch (Exception ex) {
                            return (Object) ex;
                        }
                    }));
                }
                assertTrue(listas.await(5, TimeUnit.SECONDS));
                salida.countDown();

                int creados = 0;
                int genericos = 0;
                String tokenCreado = null;
                for (Future<Object> futuro : futuros) {
                    Object resultado = futuro.get(20, TimeUnit.SECONDS);
                    assertTrue(resultado instanceof QuieroMiTarjetaResponse, "resultado: " + resultado);
                    QuieroMiTarjetaResponse respuesta = (QuieroMiTarjetaResponse) resultado;
                    if (respuesta.tarjetaToken() != null) {
                        creados++;
                        tokenCreado = respuesta.tarjetaToken();
                        assertTokenValido(tokenCreado);
                    } else {
                        genericos++;
                        assertEquals(TarjetaPublicaService.MENSAJE_GENERICO, respuesta.mensaje());
                    }
                }
                assertEquals(1, creados, "ronda " + r + ": solo una alta debe crear la tarjeta");
                assertEquals(1, genericos, "ronda " + r + ": la otra recibe el mensaje genérico");
                String telefonoE164 = "+51" + telefono;
                assertEquals(1, jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM cliente WHERE telefono_e164 = ?", Integer.class, telefonoE164));
                Long clienteId = jdbcTemplate.queryForObject(
                        "SELECT id FROM cliente WHERE telefono_e164 = ?", Long.class, telefonoE164);
                assertEquals(tokenCreado, jdbcTemplate.queryForObject(
                        "SELECT tarjeta_token FROM cliente WHERE id = ?", String.class, clienteId));
                assertEquals(1, jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM auditoria WHERE accion = 'tarjeta.crear_publica' AND entidad_id = ?",
                        Integer.class, clienteId));
                assertEquals(200, estado(getPublico("/api/publico/tarjetas/" + tokenCreado)));
            }
        } finally {
            ejecutor.shutdownNow();
        }
    }
}
