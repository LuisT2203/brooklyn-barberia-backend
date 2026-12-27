package pe.terandigital.barberia.publico;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

/** Turnstile deshabilitado: no exige token, no llama al verificador y la reserva sigue igual. */
@SpringBootTest(properties = {
        "app.publico.turnstile.habilitado=false",
        "app.publico.turnstile.verificador=fake"
})
@AutoConfigureMockMvc
@Import(RelojMutableConfig.class)
class TurnstileDeshabilitadoIntegracionTest extends PublicoBaseIntegracionTest {

    @Autowired
    private VerificadorTurnstileFalso verificador;

    @BeforeEach
    void limpiarVerificador() {
        verificador.limpiar();
    }

    @Test
    void deshabilitadoNoLlamaAlVerificadorYReservaSigueIgual() throws Exception {
        MvcResult resultado = reservarValida(
                corte.getId(), leo.getId(), "2026-12-21T16:00", "Ana Pérez", "987654321");
        assertEquals(201, resultado.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(resultado));
        assertEquals("PENDIENTE", ApiPruebaSoporte.json(resultado, "$.estado"));
        assertTrue(ApiPruebaSoporte.json(resultado, "$.gestionToken").matches("^[A-Za-z0-9_-]{43}$"));
        assertEquals(0, verificador.totalLlamadas());
        assertEquals(1, citaRepository.count());
    }
}
