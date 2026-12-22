package pe.terandigital.barberia.fidelidad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.security.UsuarioPrincipal;
import pe.terandigital.barberia.exception.ConflictoConCodigoException;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;

import pe.terandigital.barberia.dto.CanjearRequest;
import pe.terandigital.barberia.dto.SelloOperacionResponse;
import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.service.SelloService;
/**
 * Ajustes manuales y canje de premio del dueño: validaciones, saldo negativo rechazado,
 * descuento con remanente, premio no disponible, canje con programa inactivo, permisos,
 * auditoría/historial con actor dueño y concurrencia real de dos canjes con saldo justo.
 */
class AjustesYCanjesIntegracionTest extends FidelidadBaseIntegracionTest {

    @Autowired
    private SelloService selloService;

    private MvcResult ajustar(MvcResult sesionResultado, long clienteId, int delta, String motivo) throws Exception {
        return postCon(sesionDueno(), "/api/admin/clientes/" + clienteId + "/sellos", jsonAjuste(delta, motivo));
    }

    @Test
    void ajusteManualValidaAuditaYRechazaSaldoNegativo() throws Exception {
        var sesion = sesionDueno();
        ClienteCreado cliente = crearCliente(sesion, "Ajuste Cliente", "987000051");

        MvcResult positivo = postCon(sesion, "/api/admin/clientes/" + cliente.id() + "/sellos",
                jsonAjuste(5, "  Bono   bienvenida "));
        assertEquals(201, estado(positivo), cuerpo(positivo));
        long evento1 = numero(positivo, "$.eventoId");
        assertEquals("AJUSTE", texto(positivo, "$.tipo"));
        assertEquals(5, numero(positivo, "$.delta"));
        assertEquals(5, numero(positivo, "$.sellosActuales"));
        assertEquals(10, numero(positivo, "$.sellosRequeridos"));
        assertEquals(false, booleano(positivo, "$.premioListo"));
        assertEquals(false, booleano(positivo, "$.replay"));
        assertEquals(admin.getId(), numero(positivo, "$.registradoPor.usuarioId"));
        assertEquals("Administrador Brooklyn", texto(positivo, "$.registradoPor.nombre"));
        assertEquals("DUENO", texto(positivo, "$.registradoPor.rol"));

        assertEquals("AJUSTE", jdbcTemplate.queryForObject("SELECT tipo FROM evento_sello WHERE id = ?", String.class, evento1));
        assertEquals(5, jdbcTemplate.queryForObject("SELECT delta FROM evento_sello WHERE id = ?", Integer.class, evento1));
        assertEquals("Bono bienvenida", jdbcTemplate.queryForObject("SELECT motivo FROM evento_sello WHERE id = ?", String.class, evento1));
        assertEquals(admin.getId(), jdbcTemplate.queryForObject("SELECT usuario_id FROM evento_sello WHERE id = ?", Long.class, evento1));
        Long auditoriaUsuario = jdbcTemplate.queryForObject(
                "SELECT usuario_id FROM auditoria WHERE accion = 'sello.ajuste' AND entidad = 'evento_sello' AND entidad_id = ?",
                Long.class, evento1);
        assertEquals(admin.getId(), auditoriaUsuario);
        String datos = jdbcTemplate.queryForObject(
                "SELECT datos_json FROM auditoria WHERE accion = 'sello.ajuste' AND entidad_id = ?", String.class, evento1)
                .replaceAll("\\s+", "");
        assertTrue(datos.contains("\"delta\":5"), datos);
        assertTrue(datos.contains("\"saldoAnterior\":0"), datos);
        assertTrue(datos.contains("\"saldoNuevo\":5"), datos);

        MvcResult negativo = postCon(sesion, "/api/admin/clientes/" + cliente.id() + "/sellos",
                jsonAjuste(-2, "Corrección de conteo"));
        assertEquals(201, estado(negativo), cuerpo(negativo));
        assertEquals(3, numero(negativo, "$.sellosActuales"));
        assertEquals(-2, numero(negativo, "$.delta"));

        // Historial descendente: primero -2, luego +5; ambos con actor dueño.
        MvcResult historial = getCon(sesion, "/api/admin/clientes/" + cliente.id() + "/sellos");
        assertEquals(200, estado(historial), cuerpo(historial));
        assertEquals(3, numero(historial, "$.sellosActuales"));
        assertEquals(2, numero(historial, "$.eventos.length()"));
        assertEquals(-2, numero(historial, "$.eventos[0].delta"));
        assertEquals("Corrección de conteo", texto(historial, "$.eventos[0].motivo"));
        assertEquals("AJUSTE", texto(historial, "$.eventos[0].tipo"));
        assertEquals("2026-12-21T10:10", texto(historial, "$.eventos[0].fecha"));
        assertEquals("Administrador Brooklyn", texto(historial, "$.eventos[0].registradoPor.nombre"));
        assertEquals("DUENO", texto(historial, "$.eventos[0].registradoPor.rol"));
        assertEquals(5, numero(historial, "$.eventos[1].delta"));
        assertEquals(evento1, numero(historial, "$.eventos[1].id"));

        // Ajuste que dejaría saldo negativo → 409 SALDO_INSUFICIENTE sin evento ni auditoría nuevos.
        MvcResult excede = postCon(sesion, "/api/admin/clientes/" + cliente.id() + "/sellos",
                jsonAjuste(-4, "Intento negativo"));
        assertEquals(409, estado(excede), cuerpo(excede));
        assertEquals("SALDO_INSUFICIENTE", texto(excede, "$.codigo"));
        assertEquals(2, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM evento_sello", Integer.class));
        assertEquals(2, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auditoria WHERE accion = 'sello.ajuste'", Integer.class));
        assertEquals(3, numero(getCon(sesion, "/api/admin/clientes/" + cliente.id()), "$.sellosActuales"));

        // Validaciones de delta y motivo (400), sin tocar datos.
        String[] invalidos = {
                jsonAjuste(0, "Motivo válido"),
                jsonAjuste(101, "Motivo válido"),
                jsonAjuste(-101, "Motivo válido"),
                jsonAjuste(null, "Motivo válido"),
                jsonAjuste(1, null),
                jsonAjuste(1, "  "),
                jsonAjuste(1, "ab"),
                jsonAjuste(1, "x".repeat(201)),
                "{\"delta\":\"abc\",\"motivo\":\"Motivo válido\"}",
                "{}"
        };
        for (String body : invalidos) {
            MvcResult malo = postCon(sesion, "/api/admin/clientes/" + cliente.id() + "/sellos", body);
            assertEquals(400, estado(malo), "body: " + body + " → " + cuerpo(malo));
        }
        assertEquals(400, estado(postCon(sesion, "/api/admin/clientes/" + cliente.id() + "/sellos", "{")));
        assertEquals(400, estado(postCon(sesion, "/api/admin/clientes/" + cliente.id() + "/sellos", "null")));
        assertEquals(2, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM evento_sello", Integer.class));

        // Permisos: barbero 403, anónimo 401, otro negocio 404.
        var sesionLeo = sesionLeo();
        MvcResult barbero = postCon(sesionLeo, "/api/admin/clientes/" + cliente.id() + "/sellos",
                jsonAjuste(1, "Intento barbero"));
        assertEquals(403, estado(barbero), cuerpo(barbero));
        assertEquals("Acceso denegado", texto(barbero, "$.mensaje"));
        mockMvc.perform(ApiPruebaSoporte.postJson("/api/admin/clientes/" + cliente.id() + "/sellos",
                        jsonAjuste(1, "Intento anónimo"), ApiPruebaSoporte.obtenerCsrf(mockMvc)))
                .andExpect(status().isUnauthorized());
        var sesionOtro = sesionOtroDueno();
        MvcResult ajeno = postCon(sesionOtro, "/api/admin/clientes/" + cliente.id() + "/sellos",
                jsonAjuste(1, "Intento ajeno"));
        assertEquals(404, estado(ajeno), cuerpo(ajeno));
        assertEquals("Cliente no encontrado", texto(ajeno, "$.mensaje"));

        // Con el programa inactivo el dueño puede seguir ajustando (no así registrar visitas).
        fijarConfig(10, false);
        MvcResult ajusteInactivo = postCon(sesion, "/api/admin/clientes/" + cliente.id() + "/sellos",
                jsonAjuste(1, "Ajuste con programa pausado"));
        assertEquals(201, estado(ajusteInactivo), cuerpo(ajusteInactivo));
        assertEquals(4, numero(ajusteInactivo, "$.sellosActuales"));
        assertEquals(false, booleano(ajusteInactivo, "$.programaActivo"));
    }

    @Test
    void canjeDescuentaSellosRequeridosConservaRemanenteYRechazaSiNoAlcanza() throws Exception {
        var sesion = sesionDueno();
        fijarConfig(3, true);
        ClienteCreado cliente = crearCliente(sesion, "Canje Cliente", "987000061");
        assertEquals(201, estado(postCon(sesion, "/api/admin/clientes/" + cliente.id() + "/sellos",
                jsonAjuste(4, "Sellos ganados"))));

        // Canjear con remanente (4 - 3 = 1) y nota opcional.
        MvcResult canje = postCon(sesion, "/api/admin/clientes/" + cliente.id() + "/canjear",
                "{\"motivo\":\"  Cliente feliz \"}");
        assertEquals(200, estado(canje), cuerpo(canje));
        long eventoId = numero(canje, "$.eventoId");
        assertEquals("CANJE", texto(canje, "$.tipo"));
        assertEquals(-3, numero(canje, "$.delta"));
        assertEquals(1, numero(canje, "$.sellosActuales"));
        assertEquals(3, numero(canje, "$.sellosRequeridos"));
        assertEquals(false, booleano(canje, "$.premioListo"));
        assertEquals(false, booleano(canje, "$.replay"));
        assertEquals(admin.getId(), numero(canje, "$.registradoPor.usuarioId"));
        assertEquals("Administrador Brooklyn", texto(canje, "$.registradoPor.nombre"));
        assertEquals("DUENO", texto(canje, "$.registradoPor.rol"));
        assertEquals("CANJE", jdbcTemplate.queryForObject("SELECT tipo FROM evento_sello WHERE id = ?", String.class, eventoId));
        assertEquals(-3, jdbcTemplate.queryForObject("SELECT delta FROM evento_sello WHERE id = ?", Integer.class, eventoId));
        assertEquals("Canje: Corte gratis · Cliente feliz",
                jdbcTemplate.queryForObject("SELECT motivo FROM evento_sello WHERE id = ?", String.class, eventoId));
        assertEquals(admin.getId(), jdbcTemplate.queryForObject("SELECT usuario_id FROM evento_sello WHERE id = ?", Long.class, eventoId));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auditoria WHERE accion = 'sello.canje' AND entidad = 'evento_sello' AND entidad_id = ? AND usuario_id = ?",
                Integer.class, eventoId, admin.getId()));

        // Historial: el CANJE queda primero con motivo y actor dueño.
        MvcResult historial = getCon(sesion, "/api/admin/clientes/" + cliente.id() + "/sellos");
        assertEquals(1, numero(historial, "$.sellosActuales"));
        assertEquals(2, numero(historial, "$.eventos.length()"));
        assertEquals("CANJE", texto(historial, "$.eventos[0].tipo"));
        assertEquals(-3, numero(historial, "$.eventos[0].delta"));
        assertEquals("Canje: Corte gratis · Cliente feliz", texto(historial, "$.eventos[0].motivo"));
        assertEquals("Administrador Brooklyn", texto(historial, "$.eventos[0].registradoPor.nombre"));
        assertEquals("DUENO", texto(historial, "$.eventos[0].registradoPor.rol"));
        assertNull(ApiPruebaSoporte.jsonCrudo(historial, "$.eventos[0].servicioNombre"));

        // Saldo insuficiente → 409 PREMIO_NO_DISPONIBLE sin evento ni auditoría.
        MvcResult insuficiente = postCon(sesion, "/api/admin/clientes/" + cliente.id() + "/canjear", "{}");
        assertEquals(409, estado(insuficiente), cuerpo(insuficiente));
        assertEquals("PREMIO_NO_DISPONIBLE", texto(insuficiente, "$.codigo"));
        assertEquals(2, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM evento_sello", Integer.class));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auditoria WHERE accion = 'sello.canje'", Integer.class));

        // Si el saldo restante vuelve a alcanzar, el premio sigue/queda listo tras canjear.
        ClienteCreado otro = crearCliente(sesion, "Canje Doble", "987000062");
        assertEquals(201, estado(postCon(sesion, "/api/admin/clientes/" + otro.id() + "/sellos",
                jsonAjuste(6, "Dos premios"))));
        MvcResult primerCanje = postCon(sesion, "/api/admin/clientes/" + otro.id() + "/canjear", null);
        assertEquals(200, estado(primerCanje), cuerpo(primerCanje));
        assertEquals(3, numero(primerCanje, "$.sellosActuales"));
        assertEquals(true, booleano(primerCanje, "$.premioListo"), "con 3 restantes y 3 requeridos sigue listo");
        assertEquals("Canje: Corte gratis",
                jdbcTemplate.queryForObject("SELECT motivo FROM evento_sello WHERE id = ?", String.class,
                        numero(primerCanje, "$.eventoId")));
        assertEquals(200, estado(postCon(sesion, "/api/admin/clientes/" + otro.id() + "/canjear",
                "{\"motivo\":null}")));
        assertEquals(0, numero(getCon(sesion, "/api/admin/clientes/" + otro.id()), "$.sellosActuales"));

        // Con el programa inactivo se pueden canjear premios ya ganados.
        ClienteCreado pausa = crearCliente(sesion, "Canje Pausa", "987000063");
        assertEquals(201, estado(postCon(sesion, "/api/admin/clientes/" + pausa.id() + "/sellos",
                jsonAjuste(3, "Premio ganado"))));
        fijarConfig(3, false);
        MvcResult canjePausa = postCon(sesion, "/api/admin/clientes/" + pausa.id() + "/canjear", "{}");
        assertEquals(200, estado(canjePausa), cuerpo(canjePausa));
        assertEquals(0, numero(canjePausa, "$.sellosActuales"));
        assertEquals(false, booleano(canjePausa, "$.programaActivo"));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM evento_sello WHERE cliente_id = ? AND tipo = 'CANJE'", Integer.class, pausa.id()));

        // Permisos: barbero 403, anónimo 401, otro negocio 404.
        var sesionLeo = sesionLeo();
        assertEquals(403, estado(postCon(sesionLeo, "/api/admin/clientes/" + cliente.id() + "/canjear", "{}")));
        mockMvc.perform(ApiPruebaSoporte.postJson("/api/admin/clientes/" + cliente.id() + "/canjear",
                        "{}", ApiPruebaSoporte.obtenerCsrf(mockMvc)))
                .andExpect(status().isUnauthorized());
        var sesionOtro = sesionOtroDueno();
        MvcResult ajeno = postCon(sesionOtro, "/api/admin/clientes/" + cliente.id() + "/canjear", "{}");
        assertEquals(404, estado(ajeno), cuerpo(ajeno));
        assertEquals("Cliente no encontrado", texto(ajeno, "$.mensaje"));
    }

    @Test
    void canjesConcurrentesConSaldoJustoUnoGanaYOtroRecibe409() throws Exception {
        var sesion = sesionDueno();
        fijarConfig(3, true);
        ClienteCreado cliente = crearCliente(sesion, "Canje Concurrente", "987000071");
        MvcResult ajuste = postCon(sesion, "/api/admin/clientes/" + cliente.id() + "/sellos",
                jsonAjuste(3, "Saldo justo para un premio"));
        assertEquals(201, estado(ajuste), cuerpo(ajuste));

        UsuarioPrincipal principal = UsuarioPrincipal.desde(admin);
        ExecutorService ejecutor = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch listas = new CountDownLatch(2);
            CountDownLatch salida = new CountDownLatch(1);
            List<Future<Object>> futuros = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                final int n = i;
                futuros.add(ejecutor.submit(() -> {
                    listas.countDown();
                    salida.await(5, TimeUnit.SECONDS);
                    try {
                        return (Object) selloService.canjear(principal, cliente.id(),
                                new CanjearRequest("Canje simultáneo " + n));
                    } catch (Exception ex) {
                        return (Object) ex;
                    }
                }));
            }
            assertTrue(listas.await(5, TimeUnit.SECONDS));
            salida.countDown();

            int exitos = 0;
            int rechazos = 0;
            for (Future<Object> futuro : futuros) {
                Object resultado = futuro.get(20, TimeUnit.SECONDS);
                if (resultado instanceof SelloOperacionResponse respuesta) {
                    exitos++;
                    assertEquals(-3, respuesta.delta());
                    assertEquals(0, respuesta.sellosActuales());
                } else {
                    ConflictoConCodigoException conflicto = assertInstanceOf(
                            ConflictoConCodigoException.class, resultado, () -> "resultado: " + resultado);
                    assertEquals("PREMIO_NO_DISPONIBLE", conflicto.getCodigo());
                    rechazos++;
                }
            }
            assertEquals(1, exitos, "solo un canje puede tener éxito con saldo justo");
            assertEquals(1, rechazos, "el otro canje recibe 409 PREMIO_NO_DISPONIBLE");
            assertEquals(1, jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM evento_sello WHERE cliente_id = ? AND tipo = 'CANJE'",
                    Integer.class, cliente.id()));
            assertEquals(0, jdbcTemplate.queryForObject(
                    "SELECT COALESCE(SUM(delta), 0) FROM evento_sello WHERE cliente_id = ?",
                    Integer.class, cliente.id()));
            assertEquals(1, jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM auditoria WHERE accion = 'sello.canje' AND usuario_id = ?",
                    Integer.class, admin.getId()));

            MvcResult historial = getCon(sesion, "/api/admin/clientes/" + cliente.id() + "/sellos");
            assertEquals(0, numero(historial, "$.sellosActuales"));
            assertEquals(2, numero(historial, "$.eventos.length()"));
            assertEquals("CANJE", texto(historial, "$.eventos[0].tipo"));
        } finally {
            ejecutor.shutdownNow();
        }
    }
}
