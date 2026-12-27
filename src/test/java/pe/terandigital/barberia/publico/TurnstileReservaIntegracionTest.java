package pe.terandigital.barberia.publico;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.RelojMutableConfig;
import pe.terandigital.barberia.soporte.VerificadorTurnstileFalso;

/**
 * Anti-abuso con Turnstile habilitado y verificador falso: sin token o rechazado → 400
 * VERIFICACION_HUMANA_FALLIDA sin crear cita; válido → 201 como hoy y el verificador recibe
 * token e IP (remoteAddr); el token no se guarda en auditoría.
 */
@SpringBootTest(properties = {
        "app.publico.turnstile.habilitado=true",
        "app.publico.turnstile.secret-key=test-turnstile-secret-ficticio",
        "app.publico.turnstile.verificador=fake"
})
@AutoConfigureMockMvc
@Import(RelojMutableConfig.class)
class TurnstileReservaIntegracionTest extends PublicoBaseIntegracionTest {

    @Autowired
    private VerificadorTurnstileFalso verificador;

    @BeforeEach
    void limpiarVerificador() {
        verificador.limpiar();
    }

    private String cuerpoReserva(String token) {
        String base = jsonReserva(
                corte.getId(), leo.getId(), "2026-12-21T16:00", "Ana Pérez", "987654321", true);
        return token == null
                ? base
                : base.substring(0, base.length() - 1) + ",\"turnstileToken\":" + esc(token) + "}";
    }

    private MvcResult reservar(String token, String ip, String ruta) throws Exception {
        var pedido = post(ruta)
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content(cuerpoReserva(token));
        if (ip != null) {
            pedido.with(req -> {
                req.setRemoteAddr(ip);
                return req;
            });
        }
        return mockMvc.perform(pedido).andReturn();
    }

    @Test
    void sinTokenDevuelve400CodigoYNoCreaCita() throws Exception {
        MvcResult resultado = reservar(null, null, "/api/publico/b/brooklyn/citas");
        assertEquals(400, resultado.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(resultado));
        assertEquals("VERIFICACION_HUMANA_FALLIDA", ApiPruebaSoporte.json(resultado, "$.codigo"));
        assertEquals("No pudimos verificar que eres una persona. Actualiza la página e inténtalo de nuevo.",
                ApiPruebaSoporte.json(resultado, "$.mensaje"));
        assertEquals(0, citaRepository.count());
        assertEquals(0, clienteRepository.count());
        assertEquals(1, verificador.totalLlamadas());
        assertNull(verificador.llamadas().get(0));
        assertFalse(verificador.transaccionActivaEnUltimaLlamada());
    }

    @Test
    void tokenRechazadoDevuelve400YNoCreaCita() throws Exception {
        verificador.rechazar();
        MvcResult resultado = reservar("token-rechazado-123", null, "/api/publico/b/brooklyn/citas");
        assertEquals(400, resultado.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(resultado));
        assertEquals("VERIFICACION_HUMANA_FALLIDA", ApiPruebaSoporte.json(resultado, "$.codigo"));
        assertEquals(0, citaRepository.count());
        assertEquals(1, verificador.totalLlamadas());
        assertEquals("token-rechazado-123", verificador.llamadas().get(0));
    }

    @Test
    void tokenValidoCreaReservaComoHoyYVerificaConTokenEIp() throws Exception {
        MvcResult resultado = reservar("token-valido-123", "203.0.113.7", "/api/publico/b/brooklyn/citas");
        assertEquals(201, resultado.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(resultado));
        assertEquals("PENDIENTE", ApiPruebaSoporte.json(resultado, "$.estado"));
        assertTrue(ApiPruebaSoporte.json(resultado, "$.gestionToken").matches("^[A-Za-z0-9_-]{43}$"));
        assertEquals("2026-12-21T16:00", ApiPruebaSoporte.json(resultado, "$.inicio"));
        assertEquals("2026-12-21T16:30", ApiPruebaSoporte.json(resultado, "$.fin"));
        assertEquals("Corte clásico", ApiPruebaSoporte.json(resultado, "$.servicioNombre"));
        assertEquals("Leo", ApiPruebaSoporte.json(resultado, "$.barberoNombre"));
        assertEquals("Ana Pérez", ApiPruebaSoporte.json(resultado, "$.clienteNombre"));
        assertEquals(1, citaRepository.count());
        assertEquals(1, verificador.totalLlamadas());
        assertEquals("token-valido-123", verificador.llamadas().get(0));
        assertEquals("203.0.113.7", verificador.ultimaIp());
        assertFalse(verificador.transaccionActivaEnUltimaLlamada(),
                "Turnstile debe verificarse fuera de la transacción");
        String auditoria = jdbcTemplate.queryForObject(
                "SELECT datos_json FROM auditoria WHERE accion = 'cita.crear_publica'", String.class);
        assertFalse(auditoria.contains("token-valido-123"));
    }
}
