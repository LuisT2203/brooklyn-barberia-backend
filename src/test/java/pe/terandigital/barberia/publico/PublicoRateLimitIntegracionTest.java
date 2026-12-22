package pe.terandigital.barberia.publico;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThan;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.RelojMutableConfig;

/**
 * Límites de uso de la API pública con umbrales bajos por propiedades: consulta por IP,
 * escritura por IP y creación por teléfono. Devuelven 429 con Retry-After y código
 * DEMASIADAS_SOLICITUDES; la IP es remoteAddr (X-Forwarded-For se ignora).
 */
@SpringBootTest(properties = {
        "app.publico.limite-consulta-ip=4",
        "app.publico.limite-escritura-ip=3",
        "app.publico.limite-telefono=2"
})
@AutoConfigureMockMvc
@Import(RelojMutableConfig.class)
class PublicoRateLimitIntegracionTest extends PublicoBaseIntegracionTest {

    @Test
    void limiteDeConsultasPorIpDevuelve429ConRetryAfterEIgnoraXForwardedFor() throws Exception {
        for (int i = 0; i < 4; i++) {
            mockMvc.perform(get("/api/publico/b/brooklyn/disponibilidad")
                            .param("fecha", "2026-12-22")
                            .param("servicioId", corte.getId().toString())
                            .param("barberoId", leo.getId().toString()))
                    .andExpect(status().isOk());
        }

        // El quinto intento desde la misma IP (aunque falsifique X-Forwarded-For) → 429.
        MvcResult bloqueado = mockMvc.perform(get("/api/publico/b/brooklyn/disponibilidad")
                        .header("X-Forwarded-For", "8.8.8.8")
                        .param("fecha", "2026-12-22")
                        .param("servicioId", corte.getId().toString())
                        .param("barberoId", leo.getId().toString()))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.codigo").value("DEMASIADAS_SOLICITUDES"))
                .andExpect(jsonPath("$.mensaje", containsString("Demasiadas solicitudes")))
                .andReturn();
        long retryAfter = Long.parseLong(bloqueado.getResponse().getHeader("Retry-After"));
        assertTrue(retryAfter >= 1 && retryAfter <= 60, "Retry-After razonable: " + retryAfter);

        // Otro endpoint de consulta comparte el límite de la IP.
        mockMvc.perform(get("/api/publico/citas/cualquiera"))
                .andExpect(status().isTooManyRequests());

        // Reiniciar el servicio (como en pruebas o reinicio controlado) vuelve a permitir.
        limiteUsoService.reiniciar();
        mockMvc.perform(get("/api/publico/b/brooklyn/disponibilidad")
                        .param("fecha", "2026-12-22")
                        .param("servicioId", corte.getId().toString())
                        .param("barberoId", leo.getId().toString()))
                .andExpect(status().isOk());
    }

    @Test
    void limiteDeEscriturasPorIpCuentaTambienSolicitudesInvalidas() throws Exception {
        String cuerpoInvalido = jsonReserva(
                corte.getId(), leo.getId(), "2026-12-22T12:00", "Ana", "123", true);
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(postJsonPublico("/api/publico/b/brooklyn/citas", cuerpoInvalido))
                    .andExpect(status().isBadRequest());
        }

        // La cuarta escritura desde la misma IP ya está limitada, aunque el cuerpo sea válido.
        mockMvc.perform(postJsonPublico(
                        "/api/publico/b/brooklyn/citas",
                        jsonReserva(corte.getId(), leo.getId(), "2026-12-22T12:00", "Ana", "987654321", true)))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.codigo").value("DEMASIADAS_SOLICITUDES"))
                .andExpect(jsonPath("$.mensaje", containsString("Demasiados intentos")));

        // Escrituras de gestión (reprogramar/cancelar) comparten el límite de escritura por IP.
        mockMvc.perform(post("/api/publico/citas/cualquiera/cancelar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isTooManyRequests());

        assertEquals(0, citaRepository.count());
        assertEquals(0, clienteRepository.count());
    }

    @Test
    void limitePorTelefonoDevuelve429AunqueCambieLaIp() throws Exception {
        String telefono = "900000010";
        // 1er intento desde IP A: reserva creada (consume 1 de 2 intentos del teléfono).
        mockMvc.perform(postJsonPublico(
                                "/api/publico/b/brooklyn/citas",
                                jsonReserva(corte.getId(), leo.getId(), "2026-12-21T12:00",
                                        "Ana", telefono, true))
                        .with(req -> {
                            req.setRemoteAddr("10.0.0.1");
                            return req;
                        }))
                .andExpect(status().isCreated());

        // 2do intento desde IP B: choca con el tope de citas activas (consume el 2do intento).
        MvcResult segundo = mockMvc.perform(postJsonPublico(
                                "/api/publico/b/brooklyn/citas",
                                jsonReserva(corte.getId(), dani.getId(), "2026-12-21T12:30",
                                        "Ana", telefono, true))
                        .with(req -> {
                            req.setRemoteAddr("10.0.0.2");
                            return req;
                        }))
                .andReturn();
        assertEquals(409, segundo.getResponse().getStatus());
        assertEquals("LIMITE_CITAS_ACTIVAS", ApiPruebaSoporte.json(segundo, "$.codigo"));

        // 3er intento desde IP C con el mismo teléfono → 429 por límite del teléfono.
        mockMvc.perform(postJsonPublico(
                                "/api/publico/b/brooklyn/citas",
                                jsonReserva(corte.getId(), leo.getId(), "2026-12-21T13:00",
                                        "Ana", telefono, true))
                        .with(req -> {
                            req.setRemoteAddr("10.0.0.3");
                            return req;
                        }))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(header().string("Retry-After", containsString("")))
                .andExpect(jsonPath("$.codigo").value("DEMASIADAS_SOLICITUDES"))
                .andExpect(jsonPath("$.mensaje", containsString("número")));

        // El límite es por teléfono normalizado: otro número desde la misma IP C sigue permitido.
        mockMvc.perform(postJsonPublico(
                                "/api/publico/b/brooklyn/citas",
                                jsonReserva(corte.getId(), leo.getId(), "2026-12-21T13:00",
                                        "Bruno", "900000011", true))
                        .with(req -> {
                            req.setRemoteAddr("10.0.0.3");
                            return req;
                        }))
                .andExpect(status().isCreated());
        assertEquals(2, citaRepository.count());
    }
}
