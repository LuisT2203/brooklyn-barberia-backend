package pe.terandigital.barberia.fidelidad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.soporte.ApiPruebaSoporte;

/**
 * Reserva pública y tarjeta: el cliente creado en la reserva recibe token/código y la
 * respuesta 201 incluye tarjetaToken (solo si fue creado en esa solicitud); un cliente
 * existente no expone su token en la reserva.
 */
class ReservaPublicaTarjetaIntegracionTest extends FidelidadBaseIntegracionTest {

    @Test
    void clienteNuevoEnReservaPublicaRecibeTarjetaYTokenEnRespuesta() throws Exception {
        MvcResult reserva = postPublico("/api/publico/b/brooklyn/citas",
                jsonReserva(corte.getId(), leo.getId(), "2026-12-21T12:00", "Ana Pérez", "987654321", true));
        assertEquals(201, estado(reserva), cuerpo(reserva));
        String tarjetaToken = texto(reserva, "$.tarjetaToken");
        assertTokenValido(tarjetaToken);
        assertEquals("PENDIENTE", texto(reserva, "$.estado"));
        assertTrue(texto(reserva, "$.gestionToken").matches("^[A-Za-z0-9_-]{43}$"));

        Long clienteId = jdbcTemplate.queryForObject(
                "SELECT id FROM cliente WHERE telefono_e164 = '+51987654321'", Long.class);
        assertEquals(tarjetaToken, jdbcTemplate.queryForObject(
                "SELECT tarjeta_token FROM cliente WHERE id = ?", String.class, clienteId));
        String codigo = jdbcTemplate.queryForObject(
                "SELECT tarjeta_codigo FROM cliente WHERE id = ?", String.class, clienteId);
        assertCodigoValido(codigo);
        assertEquals(LocalDateTime.of(2026, 12, 21, 15, 10), jdbcTemplate.queryForObject(
                "SELECT acepta_datos_en FROM cliente WHERE id = ?", LocalDateTime.class, clienteId));

        // La tarjeta recién creada abre en la página pública con nombre corto y próxima cita.
        MvcResult tarjeta = getPublico("/api/publico/tarjetas/" + tarjetaToken);
        assertEquals(200, estado(tarjeta), cuerpo(tarjeta));
        assertEquals("Ana P.", texto(tarjeta, "$.clienteNombre"));
        assertEquals(0, numero(tarjeta, "$.sellosActuales"));
        assertEquals("2026-12-21T12:00", texto(tarjeta, "$.proximaCita.inicio"));
        assertEquals(texto(reserva, "$.gestionToken"), texto(tarjeta, "$.proximaCita.gestionToken"));
        assertEquals("PENDIENTE", texto(tarjeta, "$.proximaCita.estado"));
        assertFalse(cuerpo(tarjeta).contains("987654321"));
    }

    @Test
    void clienteExistenteNoExponeTarjetaTokenEnLaReserva() throws Exception {
        var sesion = sesionDueno();
        ClienteCreado existente = crearCliente(sesion, "Luis Torres", "911222333");

        MvcResult reserva = postPublicoDesdeIp("/api/publico/b/brooklyn/citas",
                jsonReserva(corte.getId(), dani.getId(), "2026-12-21T13:00", "Luis Torres", "911222333", true),
                "10.30.0.1");
        assertEquals(201, estado(reserva), cuerpo(reserva));
        assertEquals("PENDIENTE", texto(reserva, "$.estado"));
        String body = cuerpo(reserva);
        assertFalse(body.contains("tarjetaToken"),
                "un cliente existente no debe exponer su tarjetaToken en la reserva");
        assertFalse(body.contains("tarjetaToken"));
        assertFalse(body.contains(existente.token()));
        assertFalse(body.contains(existente.codigo()));
        // El token del cliente no cambió y sigue funcionando en su tarjeta.
        assertEquals(existente.token(), jdbcTemplate.queryForObject(
                "SELECT tarjeta_token FROM cliente WHERE id = ?", String.class, existente.id()));
        assertEquals(existente.codigo(), jdbcTemplate.queryForObject(
                "SELECT tarjeta_codigo FROM cliente WHERE id = ?", String.class, existente.id()));
        assertEquals(200, estado(getPublico("/api/publico/tarjetas/" + existente.token())));
        assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM cliente", Integer.class));
    }
}
