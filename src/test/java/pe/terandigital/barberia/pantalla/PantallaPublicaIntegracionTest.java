package pe.terandigital.barberia.pantalla;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.model.EstadoCita;
import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.publico.PublicoBaseIntegracionTest;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte.SesionPrueba;
import pe.terandigital.barberia.soporte.RelojMutableConfig;

import pe.terandigital.barberia.model.Pantalla;
/**
 * Endpoint público de la pantalla TV (/api/publico/tv/{token}): sin sesión ni CSRF, no-store,
 * agenda de hoy solo CONFIRMADA/EN_ATENCION, orden por inicio y barbero, todos los barberos
 * activos, nombre corto del cliente sin teléfonos ni IDs de cliente, YouTube normalizado, 404
 * genérico para token inválido/inactivo/rotado y límite de consultas por IP (429).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(RelojMutableConfig.class)
class PantallaPublicaIntegracionTest extends PublicoBaseIntegracionTest {

    private SesionPrueba admin() throws Exception {
        return ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");
    }

    private void configurar(SesionPrueba admin, String youtubeUrl, boolean activa) throws Exception {
        String youtube = youtubeUrl == null ? "null" : "\"" + youtubeUrl + "\"";
        MvcResult r = ApiPruebaSoporte.putConSesion(mockMvc, "/api/admin/pantalla",
                "{\"youtubeUrl\":" + youtube + ",\"activa\":" + activa + "}", admin);
        assertEquals(200, ApiPruebaSoporte.estado(r), ApiPruebaSoporte.cuerpo(r));
    }

    private String generarEnlace(SesionPrueba admin) throws Exception {
        MvcResult r = ApiPruebaSoporte.postConSesion(mockMvc, "/api/admin/pantalla/enlace", null, admin);
        assertEquals(200, ApiPruebaSoporte.estado(r), ApiPruebaSoporte.cuerpo(r));
        String urlTv = ApiPruebaSoporte.json(r, "$.urlTv");
        assertTrue(urlTv.startsWith("/tv/"));
        return urlTv.substring("/tv/".length());
    }

    @Test
    void devuelveAgendaDeHoySoloConfirmadasYEnAtencionConNombreCortoYoutubeYNoStore() throws Exception {
        SesionPrueba admin = admin();
        configurar(admin, "https://youtu.be/vid_123-ABC", true);
        String token = generarEnlace(admin);

        // Un barbero activo sin citas también debe aparecer como columna.
        Barbero nuevo = guardarBarbero(negocio, "Nuevo", true, 5);

        Cliente juan = guardarCliente(negocio, "Juan Pérez López", "900000011");
        Cliente sofia = guardarCliente(negocio, "Sofía López Ramos", "900000012");
        Cliente esteban = guardarCliente(negocio, "Esteban Ruiz", "900000013");
        Cliente zoe = guardarCliente(negocio, "Zoe Torres", "900000014");
        Cliente luis = guardarCliente(negocio, "Luis Gómez", "900000015");
        Cliente pedro = guardarCliente(negocio, "Pedro Pendiente", "900000016");

        LocalDateTime hoy = LocalDateTime.of(2026, 12, 21, 0, 0);
        // Visibles: CONFIRMADA y EN_ATENCION de hoy. Mismo inicio (12:30) en Dani y Leo para
        // comprobar el desempate por nombre de barbero.
        guardarCita(negocio, sofia, santi, corte, hoy.withHour(11).withMinute(0), EstadoCita.CONFIRMADA);
        guardarCita(negocio, esteban, dani, corte, hoy.withHour(11).withMinute(30), EstadoCita.EN_ATENCION);
        guardarCita(negocio, juan, leo, corte, hoy.withHour(12).withMinute(0), EstadoCita.CONFIRMADA);
        guardarCita(negocio, luis, dani, corte, hoy.withHour(12).withMinute(30), EstadoCita.CONFIRMADA);
        guardarCita(negocio, zoe, leo, corte, hoy.withHour(12).withMinute(30), EstadoCita.CONFIRMADA);
        // Excluidos de hoy por estado.
        guardarCita(negocio, juan, leo, corte, hoy.withHour(10).withMinute(0), EstadoCita.COMPLETADA);
        guardarCita(negocio, sofia, dani, corte, hoy.withHour(10).withMinute(30), EstadoCita.NO_ASISTIO);
        guardarCita(negocio, pedro, leo, corte, hoy.withHour(13).withMinute(0), EstadoCita.PENDIENTE);
        guardarCita(negocio, juan, santi, corte, hoy.withHour(13).withMinute(30), EstadoCita.CANCELADA);
        guardarCita(negocio, sofia, santi, corte, hoy.withHour(14).withMinute(0), EstadoCita.EXPIRADA);
        // Excluidas por ser de otro día.
        Cita manana = guardarCita(negocio, pedro, leo, corte,
                LocalDateTime.of(2026, 12, 22, 12, 0), EstadoCita.CONFIRMADA);
        Cita ayer = guardarCita(negocio, pedro, dani, corte,
                LocalDateTime.of(2026, 12, 20, 12, 0), EstadoCita.CONFIRMADA);
        assertNotNull(manana.getId());
        assertNotNull(ayer.getId());

        // GET público sin sesión ni cookie/CSRF.
        MvcResult r = mockMvc.perform(get("/api/publico/tv/" + token))
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andReturn();
        assertEquals(200, ApiPruebaSoporte.estado(r), ApiPruebaSoporte.cuerpo(r));
        String cuerpo = ApiPruebaSoporte.cuerpo(r);

        assertEquals("brooklyn", ApiPruebaSoporte.json(r, "$.negocio.slug"));
        assertEquals("Brooklyn Barbería 2.0", ApiPruebaSoporte.json(r, "$.negocio.nombre"));
        assertNull(ApiPruebaSoporte.jsonCrudo(r, "$.negocio.logoUrl"));
        assertEquals("#C8FF3D", ApiPruebaSoporte.json(r, "$.negocio.colorMarca"));
        assertEquals("2026-12-21", ApiPruebaSoporte.json(r, "$.fecha"));

        // Todos los barberos activos en orden estable (orden, nombre, id); el inactivo no.
        List<String> nombresBarberos = ApiPruebaSoporte.jsonCrudo(r, "$.barberos[*].nombre");
        assertEquals(List.of("Leo", "Dani", "Santi", "Nuevo"), nombresBarberos);
        List<Integer> idsBarberos = ApiPruebaSoporte.jsonCrudo(r, "$.barberos[*].id");
        assertEquals(List.of(leo.getId().intValue(), dani.getId().intValue(),
                santi.getId().intValue(), nuevo.getId().intValue()), idsBarberos);
        assertFalse(idsBarberos.contains(inactivo.getId().intValue()));

        // Solo las 5 visibles, ordenadas por inicio y luego barbero.
        assertEquals(5, ((List<?>) ApiPruebaSoporte.jsonCrudo(r, "$.citas")).size());
        assertEquals("11:00", ApiPruebaSoporte.json(r, "$.citas[0].inicio"));
        assertEquals("11:30", ApiPruebaSoporte.json(r, "$.citas[0].fin"));
        assertEquals("Corte clásico", ApiPruebaSoporte.json(r, "$.citas[0].servicioNombre"));
        assertEquals("Sofía L.", ApiPruebaSoporte.json(r, "$.citas[0].clienteNombre"));
        assertEquals(santi.getId().intValue(), ((Number) ApiPruebaSoporte.jsonCrudo(r, "$.citas[0].barberoId")).intValue());
        assertEquals("Santi", ApiPruebaSoporte.json(r, "$.citas[0].barberoNombre"));
        assertEquals("CONFIRMADA", ApiPruebaSoporte.json(r, "$.citas[0].estado"));

        assertEquals("11:30", ApiPruebaSoporte.json(r, "$.citas[1].inicio"));
        assertEquals("Esteban R.", ApiPruebaSoporte.json(r, "$.citas[1].clienteNombre"));
        assertEquals("Dani", ApiPruebaSoporte.json(r, "$.citas[1].barberoNombre"));
        assertEquals("EN_ATENCION", ApiPruebaSoporte.json(r, "$.citas[1].estado"));

        assertEquals("12:00", ApiPruebaSoporte.json(r, "$.citas[2].inicio"));
        assertEquals("Juan P.", ApiPruebaSoporte.json(r, "$.citas[2].clienteNombre"));
        assertEquals("Leo", ApiPruebaSoporte.json(r, "$.citas[2].barberoNombre"));
        assertEquals("CONFIRMADA", ApiPruebaSoporte.json(r, "$.citas[2].estado"));

        // Mismo inicio 12:30: Dani antes que Leo.
        assertEquals("12:30", ApiPruebaSoporte.json(r, "$.citas[3].inicio"));
        assertEquals("Luis G.", ApiPruebaSoporte.json(r, "$.citas[3].clienteNombre"));
        assertEquals("Dani", ApiPruebaSoporte.json(r, "$.citas[3].barberoNombre"));
        assertEquals("12:30", ApiPruebaSoporte.json(r, "$.citas[4].inicio"));
        assertEquals("Zoe T.", ApiPruebaSoporte.json(r, "$.citas[4].clienteNombre"));
        assertEquals("Leo", ApiPruebaSoporte.json(r, "$.citas[4].barberoNombre"));

        // YouTube normalizado.
        assertEquals("VIDEO", ApiPruebaSoporte.json(r, "$.youtube.tipo"));
        assertEquals("vid_123-ABC", ApiPruebaSoporte.json(r, "$.youtube.id"));
        assertEquals(false, ApiPruebaSoporte.jsonCrudo(r, "$.modoLigero"));

        // Nunca datos sensibles: ni teléfonos, ni IDs de cliente, ni nombres completos, ni IDs
        // internos de cita/negocio, ni token/hash.
        for (String prohibido : new String[] {
                "90000001", "900000011", "987654321", "912559429",
                "\"clienteId\"", "\"telefono\"", "telefono", "gestionToken", "token",
                "correo", "notas", "Pedro Pendiente", "Pérez López", "Sofía López Ramos",
                "Esteban Ruiz", "\"citaId\""}) {
            assertFalse(cuerpo.contains(prohibido), "la respuesta TV no debe contener '" + prohibido + "'");
        }
        assertFalse(cuerpo.contains("\"id\":") && cuerpo.contains("\"citas\":[{\"id\""));

        // Playlist de music.youtube.com → PLAYLIST normalizado; URL vacía → youtube null.
        configurar(admin, "https://music.youtube.com/playlist?list=PLtv_123", true);
        MvcResult playlist = mockMvc.perform(get("/api/publico/tv/" + token)).andReturn();
        assertEquals(200, ApiPruebaSoporte.estado(playlist), ApiPruebaSoporte.cuerpo(playlist));
        assertEquals("PLAYLIST", ApiPruebaSoporte.json(playlist, "$.youtube.tipo"));
        assertEquals("PLtv_123", ApiPruebaSoporte.json(playlist, "$.youtube.id"));
        assertEquals(5, ((List<?>) ApiPruebaSoporte.jsonCrudo(playlist, "$.citas")).size());

        // Modo TV ligero guardado desde el panel viaja al endpoint público.
        MvcResult conLigero = ApiPruebaSoporte.putConSesion(mockMvc, "/api/admin/pantalla",
                "{\"youtubeUrl\":\"https://music.youtube.com/playlist?list=PLtv_123\",\"activa\":true,\"modoLigero\":true}",
                admin);
        assertEquals(200, ApiPruebaSoporte.estado(conLigero), ApiPruebaSoporte.cuerpo(conLigero));
        assertEquals(true, ApiPruebaSoporte.jsonCrudo(conLigero, "$.modoLigero"));
        MvcResult ligero = mockMvc.perform(get("/api/publico/tv/" + token)).andReturn();
        assertEquals(200, ApiPruebaSoporte.estado(ligero), ApiPruebaSoporte.cuerpo(ligero));
        assertEquals(true, ApiPruebaSoporte.jsonCrudo(ligero, "$.modoLigero"));
        assertEquals("PLtv_123", ApiPruebaSoporte.json(ligero, "$.youtube.id"));

        configurar(admin, null, true);
        MvcResult sinVideo = mockMvc.perform(get("/api/publico/tv/" + token)).andReturn();
        assertEquals(200, ApiPruebaSoporte.estado(sinVideo));
        assertNull(ApiPruebaSoporte.jsonCrudo(sinVideo, "$.youtube"));
    }

    @Test
    void tokenInvalidoInactivoORotadoDevuelve404GenericoSinDatos() throws Exception {
        SesionPrueba admin = admin();
        String token1 = generarEnlace(admin);
        // Con la pantalla activa el token vigente responde 200.
        assertEquals(200, ApiPruebaSoporte.estado(mockMvc.perform(get("/api/publico/tv/" + token1)).andReturn()));

        for (String token : new String[] {"no-existe", "x".repeat(43), "abc", "..."}) {
            MvcResult invalido = mockMvc.perform(get("/api/publico/tv/" + token)).andReturn();
            assertEquals(404, ApiPruebaSoporte.estado(invalido), token);
            assertEquals("Enlace de pantalla no válido", ApiPruebaSoporte.json(invalido, "$.mensaje"));
            String cuerpo = ApiPruebaSoporte.cuerpo(invalido);
            assertFalse(cuerpo.contains("barberos") || cuerpo.contains("citas") || cuerpo.contains("negocio"));
        }

        // Pantalla inactiva: el token vigente deja de servir → 404 genérico.
        configurar(admin, null, false);
        MvcResult inactiva = mockMvc.perform(get("/api/publico/tv/" + token1)).andReturn();
        assertEquals(404, ApiPruebaSoporte.estado(inactiva));
        assertEquals("Enlace de pantalla no válido", ApiPruebaSoporte.json(inactiva, "$.mensaje"));
        assertFalse(ApiPruebaSoporte.cuerpo(inactiva).contains("barberos"));

        // Al reactivarla el mismo token vuelve a responder.
        configurar(admin, null, true);
        assertEquals(200, ApiPruebaSoporte.estado(mockMvc.perform(get("/api/publico/tv/" + token1)).andReturn()));

        // Rotar el enlace: el anterior 404 y el nuevo 200.
        String token2 = generarEnlace(admin);
        assertFalse(token1.equals(token2));
        MvcResult viejo = mockMvc.perform(get("/api/publico/tv/" + token1)).andReturn();
        assertEquals(404, ApiPruebaSoporte.estado(viejo));
        assertEquals("Enlace de pantalla no válido", ApiPruebaSoporte.json(viejo, "$.mensaje"));
        assertEquals(200, ApiPruebaSoporte.estado(mockMvc.perform(get("/api/publico/tv/" + token2)).andReturn()));
    }

    @Test
    void consumeElBucketDeConsultasPorIpYDevuelve429ConRetryAfter() throws Exception {
        SesionPrueba admin = admin();
        String token = generarEnlace(admin);
        for (int i = 0; i < 120; i++) {
            MvcResult ok = mockMvc.perform(get("/api/publico/tv/" + token)).andReturn();
            assertEquals(200, ApiPruebaSoporte.estado(ok), "consulta " + (i + 1));
        }
        MvcResult bloqueado = mockMvc.perform(get("/api/publico/tv/" + token)
                        .header("X-Forwarded-For", "8.8.8.8"))
                .andExpect(header().exists("Retry-After"))
                .andReturn();
        assertEquals(429, ApiPruebaSoporte.estado(bloqueado));
        assertEquals("DEMASIADAS_SOLICITUDES", ApiPruebaSoporte.json(bloqueado, "$.codigo"));
        long retry = Long.parseLong(bloqueado.getResponse().getHeader("Retry-After"));
        assertTrue(retry >= 1 && retry <= 60);

        // Reiniciar el limitador permite consultar de nuevo.
        limiteUsoService.reiniciar();
        assertEquals(200, ApiPruebaSoporte.estado(mockMvc.perform(get("/api/publico/tv/" + token)).andReturn()));
    }
}
