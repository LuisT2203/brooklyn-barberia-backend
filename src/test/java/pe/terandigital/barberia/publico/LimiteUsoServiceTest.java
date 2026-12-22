package pe.terandigital.barberia.publico;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import pe.terandigital.barberia.soporte.MutableClock;

import pe.terandigital.barberia.service.LimiteUsoService;
/** Límite de uso en memoria: ventana deslizante, claves independientes, reinicio y reloj. */
class LimiteUsoServiceTest {

    private static final Instant T0 = Instant.parse("2026-12-21T15:10:00Z");

    private MutableClock reloj;
    private LimiteUsoService servicio;

    @BeforeEach
    void preparar() {
        reloj = new MutableClock(T0);
        servicio = new LimiteUsoService(reloj);
    }

    @Test
    void permiteHastaElMaximoYCalculaRetryAfterConVentanaDeslizante() {
        Duration ventana = Duration.ofSeconds(60);
        assertEquals(0, servicio.registrarIntento("consulta-ip", "1.2.3.4", 3, ventana));
        assertEquals(0, servicio.registrarIntento("consulta-ip", "1.2.3.4", 3, ventana));
        assertEquals(0, servicio.registrarIntento("consulta-ip", "1.2.3.4", 3, ventana));

        // Cuarto intento en el mismo instante: debe esperar 60 s desde el primero.
        assertEquals(60, servicio.registrarIntento("consulta-ip", "1.2.3.4", 3, ventana));

        reloj.avanzar(Duration.ofSeconds(30));
        assertEquals(30, servicio.registrarIntento("consulta-ip", "1.2.3.4", 3, ventana));

        // Al cumplirse la ventana del primer intento, la ventana vuelve a tener cupo.
        reloj.avanzar(Duration.ofSeconds(30));
        assertEquals(0, servicio.registrarIntento("consulta-ip", "1.2.3.4", 3, ventana));
        assertEquals(0, servicio.registrarIntento("consulta-ip", "1.2.3.4", 3, ventana));
        assertEquals(0, servicio.registrarIntento("consulta-ip", "1.2.3.4", 3, ventana));
        assertTrue(servicio.registrarIntento("consulta-ip", "1.2.3.4", 3, ventana) > 0);
    }

    @Test
    void clavesYAmbitosSonIndependientes() {
        Duration ventana = Duration.ofMinutes(1);
        for (int i = 0; i < 2; i++) {
            assertEquals(0, servicio.registrarIntento("consulta-ip", "ip-a", 2, ventana));
        }
        assertTrue(servicio.registrarIntento("consulta-ip", "ip-a", 2, ventana) > 0);
        assertEquals(0, servicio.registrarIntento("consulta-ip", "ip-b", 2, ventana));
        assertEquals(0, servicio.registrarIntento("otro-ambito", "ip-a", 2, ventana));
        assertEquals(0, servicio.registrarIntento("consulta-ip", null, 2, ventana));
    }

    @Test
    void reiniciarLimpiaTodoElEstado() {
        Duration ventana = Duration.ofMinutes(10);
        assertEquals(0, servicio.registrarIntento("escritura-ip", "ip-a", 1, ventana));
        assertTrue(servicio.registrarIntento("escritura-ip", "ip-a", 1, ventana) > 0);

        servicio.reiniciar();

        assertEquals(0, servicio.registrarIntento("escritura-ip", "ip-a", 1, ventana));
    }

    @Test
    void maximoCeroDesactivaElLimite() {
        assertEquals(0, servicio.registrarIntento("x", "y", 0, Duration.ofSeconds(1)));
        assertEquals(0, servicio.registrarIntento("x", "y", -5, Duration.ofSeconds(1)));
        assertEquals(0, servicio.registrarIntento("x", "y", 2, Duration.ZERO));
    }
}
