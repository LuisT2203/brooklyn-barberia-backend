package pe.terandigital.barberia.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import pe.terandigital.barberia.config.AppProperties;
import pe.terandigital.barberia.soporte.MutableClock;

import pe.terandigital.barberia.service.IntentosLoginService;
class IntentosLoginServiceTest {

    private static final Instant INICIO = Instant.parse("2026-12-20T12:00:00Z");
    private static final String CLAVE = "admin@brooklyn.pe|127.0.0.1";

    private MutableClock reloj;
    private IntentosLoginService servicio;

    @BeforeEach
    void crearServicio() {
        reloj = new MutableClock(INICIO);
        AppProperties propiedades = new AppProperties(
                false,
                new AppProperties.Auth(5, Duration.ofMinutes(15), Duration.ofMinutes(15)));
        servicio = new IntentosLoginService(reloj, propiedades);
    }

    @Test
    void cuatroFallosNoBloqueanYElQuintoActivaElBloqueo() {
        for (int i = 0; i < 4; i++) {
            assertEquals(0, servicio.registrarFallo(CLAVE), "el fallo " + (i + 1) + " no debe bloquear");
            assertEquals(0, servicio.segundosBloqueoRestantes(CLAVE));
        }

        long bloqueo = servicio.registrarFallo(CLAVE);

        assertEquals(900, bloqueo, "el quinto fallo activa 15 minutos de bloqueo");
        assertEquals(900, servicio.segundosBloqueoRestantes(CLAVE));
    }

    @Test
    void elBloqueoExpiraALosQuinceMinutos() {
        for (int i = 0; i < 5; i++) {
            servicio.registrarFallo(CLAVE);
        }
        assertTrue(servicio.segundosBloqueoRestantes(CLAVE) > 0);

        reloj.avanzar(Duration.ofMinutes(14).plusSeconds(59));
        assertEquals(1, servicio.segundosBloqueoRestantes(CLAVE));

        reloj.avanzar(Duration.ofSeconds(1));
        assertEquals(0, servicio.segundosBloqueoRestantes(CLAVE));

        // Tras expirar, el contador arranca de cero: un fallo nuevo no bloquea.
        assertEquals(0, servicio.registrarFallo(CLAVE));
    }

    @Test
    void exitoReiniciaLosFallos() {
        for (int i = 0; i < 4; i++) {
            servicio.registrarFallo(CLAVE);
        }
        servicio.registrarExito(CLAVE);

        for (int i = 0; i < 4; i++) {
            assertEquals(0, servicio.registrarFallo(CLAVE));
        }
        assertEquals(0, servicio.segundosBloqueoRestantes(CLAVE));
    }

    @Test
    void losFallosFueraDeLaVentanaNoCuentan() {
        for (int i = 0; i < 4; i++) {
            servicio.registrarFallo(CLAVE);
        }
        reloj.avanzar(Duration.ofMinutes(15).plusSeconds(1));

        // Los 4 fallos anteriores ya vencieron: este es el primer fallo de la nueva ventana.
        assertEquals(0, servicio.registrarFallo(CLAVE));
        assertEquals(0, servicio.segundosBloqueoRestantes(CLAVE));
    }

    @Test
    void clavesDistintasNoSeAfectan() {
        String otraIp = "admin@brooklyn.pe|10.0.0.9";
        for (int i = 0; i < 5; i++) {
            servicio.registrarFallo(CLAVE);
        }
        assertTrue(servicio.segundosBloqueoRestantes(CLAVE) > 0);
        assertEquals(0, servicio.segundosBloqueoRestantes(otraIp));
    }
}
