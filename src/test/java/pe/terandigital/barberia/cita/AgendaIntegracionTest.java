package pe.terandigital.barberia.cita;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.model.Servicio;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte.SesionPrueba;
import pe.terandigital.barberia.soporte.BaseIntegracionTest;
import pe.terandigital.barberia.model.RolUsuario;

import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.model.EstadoCita;
/**
 * Agenda diaria (dueño y barbero): límites UTC/hora local, filtro por barbero, permisos, shape del
 * DTO y ausencia de teléfono en la agenda del barbero.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AgendaIntegracionTest extends BaseIntegracionTest {

    /** Lunes 2026-12-21 10:00 en Lima (UTC-5). */
    private static final Instant AHORA = Instant.parse("2026-12-21T15:00:00Z");

    @TestConfiguration(proxyBeanMethods = false)
    static class RelojFijoConfig {
        @Bean
        @Primary
        Clock relojFijo() {
            return Clock.fixed(AHORA, ZoneOffset.UTC);
        }
    }

    @Autowired
    private MockMvc mockMvc;

    private record Escenario(Negocio negocio, Barbero leo, Barbero dani, Barbero santi, Servicio corte, Cliente cliente) {
    }

    private Escenario preparar(String slug) {
        Negocio negocio = guardarNegocio(slug, "Negocio " + slug);
        guardarAdminDemo(negocio);
        Barbero leo = guardarBarbero(negocio, "Leo", true, 1);
        Barbero dani = guardarBarbero(negocio, "Dani", true, 2);
        Barbero santi = guardarBarbero(negocio, "Santi", true, 3);
        guardarUsuarioBarbero(negocio, leo, "leo@brooklyn.pe", "Barbero2026!", true);
        Servicio corte = guardarServicio(negocio, "Corte clásico", "25.00", 30, 1, true);
        asignarDirecto(corte.getId(), leo.getId());
        asignarDirecto(corte.getId(), dani.getId());
        guardarHorarioSemanalDemo(negocio, leo, dani, santi);
        Cliente cliente = guardarCliente(negocio, "Juan P.", "900 000 001");
        return new Escenario(negocio, leo, dani, santi, corte, cliente);
    }

    @Test
    void duenoVeTodasLasCitasDelDiaConLimitesUtcYLocalCorrectos() throws Exception {
        Escenario e = preparar("brooklyn");
        guardarAdmin(e.negocio().getId(), "admin@otra.pe", "OtraClave2026!", "otra");

        // Citas normales del lunes 21/12/2026 (hora local Lima).
        Cita cita10 = guardarCita(e.negocio(), e.cliente(), e.leo(), e.corte(),
                LocalDateTime.of(2026, 12, 21, 10, 0), EstadoCita.CONFIRMADA);
        Cita citaDani11 = guardarCita(e.negocio(), e.cliente(), e.dani(), e.corte(),
                LocalDateTime.of(2026, 12, 21, 11, 0), EstadoCita.EN_ATENCION);
        // Límites: 23:30 del 21 en Lima = 04:30 UTC del 22; debe caer en el 21.
        Cita cita2330 = guardarCita(e.negocio(), e.cliente(), e.leo(), e.corte(),
                LocalDateTime.of(2026, 12, 21, 23, 30), EstadoCita.PENDIENTE);
        // 00:15 del 22 en Lima = 05:15 UTC del 22; debe caer en el 22 (no en el 21).
        Cita cita0015 = guardarCita(e.negocio(), e.cliente(), e.leo(), e.corte(),
                LocalDateTime.of(2026, 12, 22, 0, 15), EstadoCita.CONFIRMADA);
        // 23:45 del 20 en Lima = 04:45 UTC del 21; debe caer en el 20 (no en el 21).
        Cita cita2045 = guardarCita(e.negocio(), e.cliente(), e.leo(), e.corte(),
                LocalDateTime.of(2026, 12, 20, 23, 45), EstadoCita.CANCELADA);

        // En la base se guarda en UTC: 10:00 Lima = 15:00 UTC.
        assertEquals("2026-12-21 15:00:00", jdbcTemplate.queryForObject(
                "SELECT DATE_FORMAT(inicio, '%Y-%m-%d %H:%i:%s') FROM cita WHERE id = ?", String.class, cita10.getId()));
        assertEquals("2026-12-22 04:30:00", jdbcTemplate.queryForObject(
                "SELECT DATE_FORMAT(inicio, '%Y-%m-%d %H:%i:%s') FROM cita WHERE id = ?", String.class, cita2330.getId()));

        SesionPrueba sesion = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");

        // Agenda del 21: 3 citas ordenadas por inicio; incluye 10:00, 11:00 y 23:30; excluye 00:15 y 20/12 23:45.
        mockMvc.perform(get("/api/admin/agenda").param("fecha", "2026-12-21").session(sesion.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fecha").value("2026-12-21"))
                .andExpect(jsonPath("$.horaInicio").value("10:00"))
                .andExpect(jsonPath("$.horaFin").value("21:00"))
                .andExpect(jsonPath("$.barberos", hasSize(3)))
                .andExpect(jsonPath("$.barberos[0].id").value(e.leo().getId()))
                .andExpect(jsonPath("$.barberos[0].nombre").value("Leo"))
                .andExpect(jsonPath("$.barberos[1].nombre").value("Dani"))
                .andExpect(jsonPath("$.barberos[2].nombre").value("Santi"))
                .andExpect(jsonPath("$.citas", hasSize(3)))
                .andExpect(jsonPath("$.citas[0].id").value(cita10.getId()))
                .andExpect(jsonPath("$.citas[0].cliente.id").value(e.cliente().getId()))
                .andExpect(jsonPath("$.citas[0].cliente.nombre").value("Juan P."))
                .andExpect(jsonPath("$.citas[0].cliente.telefono").value("+51900000001"))
                .andExpect(jsonPath("$.citas[0].barberoId").value(e.leo().getId()))
                .andExpect(jsonPath("$.citas[0].barberoNombre").value("Leo"))
                .andExpect(jsonPath("$.citas[0].servicioId").value(e.corte().getId()))
                .andExpect(jsonPath("$.citas[0].servicioNombre").value("Corte clásico"))
                .andExpect(jsonPath("$.citas[0].inicio").value("2026-12-21T10:00"))
                .andExpect(jsonPath("$.citas[0].fin").value("2026-12-21T10:30"))
                .andExpect(jsonPath("$.citas[0].estado").value("CONFIRMADA"))
                .andExpect(jsonPath("$.citas[0].origen").value("ADMIN"))
                .andExpect(jsonPath("$.citas[0].precio").value(25.0))
                .andExpect(jsonPath("$.citas[0].duracionMin").value(30))
                .andExpect(jsonPath("$.citas[0].avisoNoLlegaEn").value(nullValue()))
                .andExpect(jsonPath("$.citas[0].inicioAtencionEn").value(nullValue()))
                .andExpect(jsonPath("$.citas[0].completadoEn").value(nullValue()))
                .andExpect(jsonPath("$.citas[0].noShowEn").value(nullValue()))
                .andExpect(jsonPath("$.citas[0].canceladaEn").value(nullValue()))
                .andExpect(jsonPath("$.citas[0].motivoCancelacion").value(nullValue()))
                .andExpect(jsonPath("$.citas[0].creadoEn").isNotEmpty())
                .andExpect(jsonPath("$.citas[1].id").value(citaDani11.getId()))
                .andExpect(jsonPath("$.citas[1].barberoNombre").value("Dani"))
                .andExpect(jsonPath("$.citas[1].estado").value("EN_ATENCION"))
                .andExpect(jsonPath("$.citas[2].id").value(cita2330.getId()))
                .andExpect(jsonPath("$.citas[2].inicio").value("2026-12-21T23:30"))
                .andExpect(jsonPath("$.citas[2].estado").value("PENDIENTE"));

        // Fecha 22: solo la cita 00:15; fecha 20: solo la de 23:45.
        mockMvc.perform(get("/api/admin/agenda").param("fecha", "2026-12-22").session(sesion.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.citas", hasSize(1)))
                .andExpect(jsonPath("$.citas[0].id").value(cita0015.getId()))
                .andExpect(jsonPath("$.citas[0].inicio").value("2026-12-22T00:15"));
        mockMvc.perform(get("/api/admin/agenda").param("fecha", "2026-12-20").session(sesion.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.citas", hasSize(1)))
                .andExpect(jsonPath("$.citas[0].id").value(cita2045.getId()));

        // Filtro opcional por barbero: solo las de Dani.
        mockMvc.perform(get("/api/admin/agenda").param("fecha", "2026-12-21").param("barberoId", e.dani().getId().toString())
                        .session(sesion.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.citas", hasSize(1)))
                .andExpect(jsonPath("$.citas[0].id").value(citaDani11.getId()));

        // Sin fecha: usa la fecha local de hoy (lunes 21 según reloj fijo).
        mockMvc.perform(get("/api/admin/agenda").session(sesion.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fecha").value("2026-12-21"))
                .andExpect(jsonPath("$.citas", hasSize(3)));

        // Domingo 27: el negocio cierra a las 15:00 (rango devuelto por el backend).
        mockMvc.perform(get("/api/admin/agenda").param("fecha", "2026-12-27").session(sesion.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fecha").value("2026-12-27"))
                .andExpect(jsonPath("$.horaInicio").value("10:00"))
                .andExpect(jsonPath("$.horaFin").value("15:00"))
                .andExpect(jsonPath("$.citas", hasSize(0)));

        // Fecha inválida → 400; barbero inexistente o de otro negocio → 404.
        mockMvc.perform(get("/api/admin/agenda").param("fecha", "2026-13-99").session(sesion.sesion()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensaje").value("Solicitud inválida"));
        mockMvc.perform(get("/api/admin/agenda").param("fecha", "2026-12-21").param("barberoId", "999999")
                        .session(sesion.sesion()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.mensaje").value("Barbero no encontrado"));
    }

    @Test
    void barberoVeSoloSusCitasIgnoraParametroYNoRecibeTelefono() throws Exception {
        Escenario e = preparar("brooklyn");
        guardarCita(e.negocio(), e.cliente(), e.leo(), e.corte(),
                LocalDateTime.of(2026, 12, 21, 10, 0), EstadoCita.CONFIRMADA);
        guardarCita(e.negocio(), e.cliente(), e.dani(), e.corte(),
                LocalDateTime.of(2026, 12, 21, 11, 0), EstadoCita.CONFIRMADA);
        Cita deSanti = guardarCita(e.negocio(), e.cliente(), e.santi(), e.corte(),
                LocalDateTime.of(2026, 12, 21, 12, 0), EstadoCita.CONFIRMADA);

        SesionPrueba sesionLeo = ApiPruebaSoporte.iniciarSesion(mockMvc, "leo@brooklyn.pe", "Barbero2026!");

        // Aunque pida barberoId=Dani o Santi, solo recibe las de Leo (barbero_id de la sesión).
        mockMvc.perform(get("/api/barbero/agenda")
                        .param("fecha", "2026-12-21")
                        .param("barberoId", e.dani().getId().toString())
                        .param("barberoId", e.santi().getId().toString())
                        .session(sesionLeo.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fecha").value("2026-12-21"))
                .andExpect(jsonPath("$.horaInicio").value("10:00"))
                .andExpect(jsonPath("$.horaFin").value("21:00"))
                .andExpect(jsonPath("$.citas", hasSize(1)))
                .andExpect(jsonPath("$.citas[0].barberoNombre").value("Leo"))
                .andExpect(jsonPath("$.citas[0].inicio").value("2026-12-21T10:00"))
                .andExpect(jsonPath("$.citas[0].cliente.nombre").value("Juan P."))
                .andExpect(jsonPath("$.citas[0].cliente.telefono").doesNotExist());

        // La cita de Santi no aparece por ningún lado en la agenda de Leo.
        mockMvc.perform(get("/api/barbero/agenda").param("fecha", "2026-12-21").session(sesionLeo.sesion()))
                .andExpect(jsonPath("$.citas", hasSize(1)))
                .andExpect(jsonPath("$.citas[0].barberoId").value(e.leo().getId()));

        // Sin fecha → hoy local (reloj fijo).
        mockMvc.perform(get("/api/barbero/agenda").session(sesionLeo.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fecha").value("2026-12-21"))
                .andExpect(jsonPath("$.citas", hasSize(1)));

        // Fecha inválida → 400.
        mockMvc.perform(get("/api/barbero/agenda").param("fecha", "21/12/2026").session(sesionLeo.sesion()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensaje").value("Solicitud inválida"));

        // El dueño no entra a /api/barbero/agenda; sin sesión → 401 en ambas agendas.
        SesionPrueba sesionDueno = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");
        mockMvc.perform(get("/api/barbero/agenda").session(sesionDueno.sesion()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.mensaje").value("Acceso denegado"));
        mockMvc.perform(get("/api/admin/agenda").session(sesionLeo.sesion()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.mensaje").value("Acceso denegado"));
        mockMvc.perform(get("/api/admin/agenda"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.mensaje").value("No autenticado"));
        mockMvc.perform(get("/api/barbero/agenda"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.mensaje").value("No autenticado"));

        // Y la cita de Santi sigue intacta.
        Cita enBd = citaRepository.findById(deSanti.getId()).orElseThrow();
        assertEquals(EstadoCita.CONFIRMADA, enBd.getEstado());
    }

    private void guardarAdmin(Long negocioId, String correo, String clave, String slug) {
        Negocio negocio = guardarNegocio(slug, "Negocio " + slug);
        guardarAdmin(negocio, correo, clave, "Admin " + slug, RolUsuario.DUENO, true);
    }
}
