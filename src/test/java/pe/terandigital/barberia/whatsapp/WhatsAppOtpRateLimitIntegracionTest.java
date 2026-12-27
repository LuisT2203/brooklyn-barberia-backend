package pe.terandigital.barberia.whatsapp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.RelojMutableConfig;

/**
 * Límites antiabuso OTP con umbrales bajos por propiedades: verificación por IP y teléfono,
 * reenvío por IP y teléfono. Todos responden 429 con Retry-After y código DEMASIADAS_SOLICITUDES.
 */
@SpringBootTest(properties = {
        "app.publico.limite-verificacion-ip=2",
        "app.publico.limite-verificacion-telefono=1",
        "app.publico.limite-reenvio-ip=2",
        "app.publico.limite-reenvio-telefono=1"
})
@AutoConfigureMockMvc
@Import(RelojMutableConfig.class)
class WhatsAppOtpRateLimitIntegracionTest extends WhatsAppBaseIntegracionTest {

    @Test
    void limitesDeVerificacionPorTelefonoYPorIpDevuelven429() throws Exception {
        String token = reservarYToken("900000020");
        Long clienteId = clienteIdDeCita(idUltimaCita());
        String codigo = codigoActivoDeUltimaCita();

        // 1er intento: consume 1 de 2 por IP y 1 de 1 por teléfono; el código incorrecto da 400.
        MvcResult primero = verificar(token, codigoIncorrecto(codigo));
        esperarCodigoInvalido(primero);
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT intentos FROM codigo_whatsapp WHERE cliente_id = ?", Integer.class, clienteId));

        // 2do intento desde la misma IP: bloquea el límite por teléfono (1/hora).
        MvcResult porTelefono = verificar(token, codigo);
        esperarError(porTelefono, 429, "DEMASIADAS_SOLICITUDES", "para este número");
        assertTrue(segundosRetryAfter(porTelefono) > 3000, "ventana de una hora por teléfono");
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT intentos FROM codigo_whatsapp WHERE cliente_id = ?", Integer.class, clienteId));
        assertNull(jdbcTemplate.queryForObject(
                "SELECT telefono_verificado_en FROM cliente WHERE id = ?", LocalDateTime.class, clienteId));

        // 3er intento desde la misma IP: el límite por IP (2/10 min) se evalúa antes.
        MvcResult porIp = verificar(token, codigo);
        esperarError(porIp, 429, "DEMASIADAS_SOLICITUDES", "Demasiados intentos de verificación");
        assertTrue(!ApiPruebaSoporte.json(porIp, "$.mensaje").contains("para este número"));
        long espera = segundosRetryAfter(porIp);
        assertTrue(espera >= 1 && espera <= 600, "Retry-After dentro de la ventana de 10 minutos: " + espera);
        assertNull(jdbcTemplate.queryForObject(
                "SELECT telefono_verificado_en FROM cliente WHERE id = ?", LocalDateTime.class, clienteId));
    }

    @Test
    void limitesDeReenvioPorTelefonoYPorIpDevuelven429() throws Exception {
        String token = reservarYToken("900000021");
        Long clienteId = clienteIdDeCita(idUltimaCita());

        // 1er reenvío tras cooldown: permitido (1 de 1 por teléfono, 1 de 2 por IP).
        reloj.avanzar(Duration.ofSeconds(60));
        MvcResult primero = reenviar(token);
        assertEquals(200, primero.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(primero));
        assertEquals(2, fake.totalEnvios());
        assertEquals(2, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM codigo_whatsapp", Integer.class));

        // 2do reenvío tras cooldown: bloquea el límite por teléfono (1/hora) configurado en la prueba.
        reloj.avanzar(Duration.ofSeconds(60));
        MvcResult porTelefono = reenviar(token);
        esperarError(porTelefono, 429, "DEMASIADAS_SOLICITUDES", "varios códigos");
        assertTrue(segundosRetryAfter(porTelefono) > 0);
        assertEquals(2, fake.totalEnvios());
        assertEquals(2, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM codigo_whatsapp", Integer.class));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM codigo_whatsapp WHERE cliente_id = ? AND consumido_en IS NULL",
                Integer.class, clienteId));

        // 3er reenvío desde la misma IP: bloquea el límite por IP (2/hora) antes de evaluar el teléfono.
        MvcResult porIp = reenviar(token);
        esperarError(porIp, 429, "DEMASIADAS_SOLICITUDES", "Demasiadas solicitudes de código");
        long espera = segundosRetryAfter(porIp);
        assertTrue(espera > 3000 && espera <= 3600, "ventana de una hora por IP: " + espera);
        assertEquals(2, fake.totalEnvios());
        assertEquals(2, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM codigo_whatsapp", Integer.class));
    }
}
