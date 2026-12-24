package pe.terandigital.barberia.estadisticas;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.web.servlet.MockMvc;

import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.model.EstadoCita;
import pe.terandigital.barberia.model.EventoSello;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.model.OrigenCita;
import pe.terandigital.barberia.model.RolUsuario;
import pe.terandigital.barberia.model.Servicio;
import pe.terandigital.barberia.model.TipoEventoSello;
import pe.terandigital.barberia.model.Usuario;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte.SesionPrueba;
import pe.terandigital.barberia.soporte.BaseIntegracionTest;
import pe.terandigital.barberia.util.TiempoNegocio;

/**
 * Estadísticas del dueño: agregación de citas y fidelidad, límites de fecha en hora local Lima,
 * precios snapshot, clientes nuevos/recurrentes, validación de rango, permisos y aislamiento por
 * negocio.
 */
@SpringBootTest
@AutoConfigureMockMvc
class EstadisticasIntegracionTest extends BaseIntegracionTest {

    /** 2026-12-25 02:30 UTC = 2026-12-24 21:30 en Lima (aún es 24 en el negocio). */
    private static final Instant AHORA = Instant.parse("2026-12-25T02:30:00Z");
    private static final ZoneId LIMA = ZoneId.of("America/Lima");

    @TestConfiguration(proxyBeanMethods = false)
    static class RelojFijoConfig {
        @Bean
        @Primary
        Clock relojFijo() {
            return Clock.fixed(AHORA, LIMA);
        }
    }

    @Autowired
    private MockMvc mockMvc;

    private Negocio negocio;
    private Usuario admin;
    private Barbero leo;
    private Barbero dani;
    private Usuario usuarioLeo;
    private Servicio corte;
    private Servicio fade;
    private Cliente ana;
    private Cliente luis;
    private Cliente rosa;
    private Cliente pedro;

    private Negocio otroNegocio;
    private Usuario otroAdmin;
    private Barbero otroBarbero;
    private Servicio otroServicio;
    private Cliente otroCliente;

    @BeforeEach
    void prepararEscenario() {
        negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        admin = guardarAdminDemo(negocio);
        leo = guardarBarbero(negocio, "Leo", true, 1);
        dani = guardarBarbero(negocio, "Dani", true, 2);
        usuarioLeo = guardarUsuarioBarbero(negocio, leo, "leo@brooklyn.pe", "Barbero2026!", true);
        corte = guardarServicio(negocio, "Corte clasico", "25.00", 30, 1, true);
        fade = guardarServicio(negocio, "Fade", "30.00", 30, 2, true);
        ana = guardarCliente(negocio, "Ana Torres", "900 000 001");
        luis = guardarCliente(negocio, "Luis Perez", "900 000 002");
        rosa = guardarCliente(negocio, "Rosa Diaz", "900 000 003");
        pedro = guardarCliente(negocio, "Pedro Ruiz", "900 000 004");

        otroNegocio = guardarNegocio("otra", "Otra Barberia");
        otroAdmin = guardarAdmin(otroNegocio, "admin@otra.pe", "OtraClave2026!", "Otra Duena", RolUsuario.DUENO, true);
        otroBarbero = guardarBarbero(otroNegocio, "Otro Barbero");
        otroServicio = guardarServicio(otroNegocio, "Corte otro", "50.00", 30, 1, true);
        otroCliente = guardarCliente(otroNegocio, "Otro Cliente", "900 000 099");
    }

    private Cita guardarCitaSnapshot(
            Cliente cliente,
            Barbero barbero,
            Servicio servicio,
            LocalDateTime inicioLocal,
            EstadoCita estado,
            OrigenCita origen,
            String servicioNombre,
            String precio) {
        return guardarCitaSnapshot(
                negocio, cliente, barbero, servicio, inicioLocal, estado, origen, servicioNombre, precio);
    }

    private Cita guardarCitaSnapshot(
            Negocio dueno,
            Cliente cliente,
            Barbero barbero,
            Servicio servicio,
            LocalDateTime inicioLocal,
            EstadoCita estado,
            OrigenCita origen,
            String servicioNombre,
            String precio) {
        ZoneId zona = TiempoNegocio.zona(dueno.getZonaHoraria());
        Instant inicio = inicioLocal.atZone(zona).toInstant();
        Instant fin = inicio.plusSeconds(servicio.getDuracionMin() * 60L);
        Cita cita = new Cita(
                dueno,
                cliente,
                barbero,
                servicio,
                inicio,
                fin,
                estado,
                origen,
                servicioNombre,
                new BigDecimal(precio),
                servicio.getDuracionMin(),
                Instant.parse("2026-12-01T00:00:00Z"));
        return citaRepository.save(cita);
    }

    private EventoSello guardarEvento(
            Cliente cliente,
            Cita cita,
            TipoEventoSello tipo,
            int delta,
            String clave,
            Instant creadoEn) {
        EventoSello evento = new EventoSello(
                negocio, cliente, cita, tipo, delta, "Prueba", null, null, null, clave, creadoEn);
        return eventoRepository.save(evento);
    }

    @Test
    void duenoObtieneEstadisticasAgregadasYRespetaLimitesDeHoraLocal() throws Exception {
        // --- Citas dentro del rango 2026-12-21..2026-12-22 (lunes y martes) ---
        Cita c1 = guardarCitaSnapshot(ana, leo, corte,
                LocalDateTime.of(2026, 12, 21, 10, 0), EstadoCita.COMPLETADA, OrigenCita.ADMIN,
                "Corte clasico", "25.00");
        Cita c2 = guardarCitaSnapshot(luis, dani, fade,
                LocalDateTime.of(2026, 12, 21, 11, 0), EstadoCita.COMPLETADA, OrigenCita.PUBLICA,
                "Fade", "30.00");
        // 23:30 del 21 en Lima = 04:30 UTC del 22: debe caer en el 21 y sumar ingreso.
        Cita c3 = guardarCitaSnapshot(ana, dani, corte,
                LocalDateTime.of(2026, 12, 21, 23, 30), EstadoCita.COMPLETADA, OrigenCita.PUBLICA,
                "Corte clasico", "22.00");
        // 00:15 del 22 en Lima: cae en el 22 y no suma ingreso.
        guardarCitaSnapshot(rosa, leo, corte,
                LocalDateTime.of(2026, 12, 22, 0, 15), EstadoCita.CONFIRMADA, OrigenCita.PUBLICA,
                "Corte clasico", "25.00");
        guardarCitaSnapshot(pedro, leo, fade,
                LocalDateTime.of(2026, 12, 22, 12, 0), EstadoCita.CANCELADA, OrigenCita.ADMIN,
                "Fade", "30.00");
        guardarCitaSnapshot(ana, leo, fade,
                LocalDateTime.of(2026, 12, 22, 15, 0), EstadoCita.NO_ASISTIO, OrigenCita.PUBLICA,
                "Fade", "30.00");

        // --- Citas fuera del rango ---
        // 23:45 del 20 en Lima = 04:45 UTC del 21: no debe entrar.
        guardarCitaSnapshot(ana, leo, corte,
                LocalDateTime.of(2026, 12, 20, 23, 45), EstadoCita.COMPLETADA, OrigenCita.ADMIN,
                "Corte clasico", "25.00");
        // 00:00 del 23 en Lima = 05:00 UTC del 23: no debe entrar.
        guardarCitaSnapshot(luis, leo, corte,
                LocalDateTime.of(2026, 12, 23, 0, 0), EstadoCita.COMPLETADA, OrigenCita.PUBLICA,
                "Corte clasico", "25.00");

        // --- Otro negocio: no debe mezclarse ---
        guardarCitaSnapshot(otroNegocio, otroCliente, otroBarbero, otroServicio,
                LocalDateTime.of(2026, 12, 21, 10, 0), EstadoCita.COMPLETADA, OrigenCita.PUBLICA,
                "Corte otro", "50.00");

        // --- Eventos de fidelidad dentro del rango ---
        guardarEvento(ana, c1, TipoEventoSello.SELLO_CITA, 1, "ev-1", Instant.parse("2026-12-21T16:00:00Z"));
        guardarEvento(luis, c2, TipoEventoSello.SELLO_CITA, 1, "ev-2", Instant.parse("2026-12-21T17:00:00Z"));
        guardarEvento(luis, null, TipoEventoSello.VISITA_LOCAL, 1, "ev-3", Instant.parse("2026-12-22T14:00:00Z"));
        guardarEvento(ana, null, TipoEventoSello.AJUSTE, 2, "ev-4", Instant.parse("2026-12-22T15:00:00Z"));
        guardarEvento(ana, null, TipoEventoSello.CANJE, -10, "ev-5", Instant.parse("2026-12-22T16:00:00Z"));
        // Fuera del rango por límites exactos (23:59:59 del 20 y 00:00:00 del 23 en Lima).
        guardarEvento(ana, null, TipoEventoSello.AJUSTE, 1, "ev-6", Instant.parse("2026-12-21T04:59:59Z"));
        guardarEvento(ana, null, TipoEventoSello.AJUSTE, 1, "ev-7", Instant.parse("2026-12-23T05:00:00Z"));
        // Evento de otro negocio en el rango (se guarda con su negocio real).
        eventoRepository.save(new EventoSello(
                otroNegocio, otroCliente, null, TipoEventoSello.VISITA_LOCAL, 1, "Otra",
                null, null, null, "ev-otro", Instant.parse("2026-12-21T16:00:00Z")));

        SesionPrueba sesion = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");

        mockMvc.perform(get("/api/admin/estadisticas")
                        .param("desde", "2026-12-21")
                        .param("hasta", "2026-12-22")
                        .session(sesion.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.desde").value("2026-12-21"))
                .andExpect(jsonPath("$.hasta").value("2026-12-22"))
                .andExpect(jsonPath("$.zonaHoraria").value("America/Lima"))
                .andExpect(jsonPath("$.moneda").value("PEN"))
                // Resumen: 6 citas, 3 completadas, S/77, ticket 25.67, sin contar otros negocios.
                .andExpect(jsonPath("$.resumen.citasTotales").value(6))
                .andExpect(jsonPath("$.resumen.serviciosCompletados").value(3))
                .andExpect(jsonPath("$.resumen.ingresosTotales").value(77.0))
                .andExpect(jsonPath("$.resumen.ticketPromedio").value(25.67))
                .andExpect(jsonPath("$.resumen.citasCanceladas").value(1))
                .andExpect(jsonPath("$.resumen.citasNoAsistio").value(1))
                .andExpect(jsonPath("$.resumen.clientesAtendidos").value(2))
                .andExpect(jsonPath("$.resumen.clientesNuevos").value(1))
                .andExpect(jsonPath("$.resumen.clientesRecurrentes").value(1))
                .andExpect(jsonPath("$.resumen.reservasPublicas").value(4))
                .andExpect(jsonPath("$.resumen.reservasManuales").value(2))
                // Fidelidad: 1+1+1+2 otorgados, 10 descontados, 1 visita, 1 premio.
                .andExpect(jsonPath("$.fidelidad.sellosOtorgados").value(5))
                .andExpect(jsonPath("$.fidelidad.sellosDescontados").value(10))
                .andExpect(jsonPath("$.fidelidad.visitasRegistradas").value(1))
                .andExpect(jsonPath("$.fidelidad.premiosCanjeados").value(1))
                // Serie diaria por fecha local.
                .andExpect(jsonPath("$.serieDiaria", hasSize(2)))
                .andExpect(jsonPath("$.serieDiaria[0].fecha").value("2026-12-21"))
                .andExpect(jsonPath("$.serieDiaria[0].citas").value(3))
                .andExpect(jsonPath("$.serieDiaria[0].completadas").value(3))
                .andExpect(jsonPath("$.serieDiaria[0].ingresos").value(77.0))
                .andExpect(jsonPath("$.serieDiaria[1].fecha").value("2026-12-22"))
                .andExpect(jsonPath("$.serieDiaria[1].citas").value(3))
                .andExpect(jsonPath("$.serieDiaria[1].completadas").value(0))
                .andExpect(jsonPath("$.serieDiaria[1].ingresos").value(0.0))
                // Ranking de servicios completados y su ingreso snapshot (22.00 en c3).
                .andExpect(jsonPath("$.porServicio", hasSize(2)))
                .andExpect(jsonPath("$.porServicio[0].servicio").value("Corte clasico"))
                .andExpect(jsonPath("$.porServicio[0].completadas").value(2))
                .andExpect(jsonPath("$.porServicio[0].ingresos").value(47.0))
                .andExpect(jsonPath("$.porServicio[1].servicio").value("Fade"))
                .andExpect(jsonPath("$.porServicio[1].completadas").value(1))
                .andExpect(jsonPath("$.porServicio[1].ingresos").value(30.0))
                // Desempeño por barbero.
                .andExpect(jsonPath("$.porBarbero", hasSize(2)))
                .andExpect(jsonPath("$.porBarbero[0].barberoNombre").value("Dani"))
                .andExpect(jsonPath("$.porBarbero[0].citasTotales").value(2))
                .andExpect(jsonPath("$.porBarbero[0].completadas").value(2))
                .andExpect(jsonPath("$.porBarbero[0].ingresos").value(52.0))
                .andExpect(jsonPath("$.porBarbero[0].ticketPromedio").value(26.0))
                .andExpect(jsonPath("$.porBarbero[1].barberoNombre").value("Leo"))
                .andExpect(jsonPath("$.porBarbero[1].citasTotales").value(4))
                .andExpect(jsonPath("$.porBarbero[1].completadas").value(1))
                .andExpect(jsonPath("$.porBarbero[1].canceladas").value(1))
                .andExpect(jsonPath("$.porBarbero[1].noAsistio").value(1))
                .andExpect(jsonPath("$.porBarbero[1].ingresos").value(25.0))
                // Estados: se devuelven todos los del enum en orden.
                .andExpect(jsonPath("$.porEstado", hasSize(7)))
                .andExpect(jsonPath("$.porEstado[0].estado").value("PENDIENTE"))
                .andExpect(jsonPath("$.porEstado[0].cantidad").value(0))
                .andExpect(jsonPath("$.porEstado[1].estado").value("CONFIRMADA"))
                .andExpect(jsonPath("$.porEstado[1].cantidad").value(1))
                .andExpect(jsonPath("$.porEstado[2].estado").value("EN_ATENCION"))
                .andExpect(jsonPath("$.porEstado[3].estado").value("COMPLETADA"))
                .andExpect(jsonPath("$.porEstado[3].cantidad").value(3))
                .andExpect(jsonPath("$.porEstado[4].estado").value("NO_ASISTIO"))
                .andExpect(jsonPath("$.porEstado[4].cantidad").value(1))
                .andExpect(jsonPath("$.porEstado[5].estado").value("CANCELADA"))
                .andExpect(jsonPath("$.porEstado[5].cantidad").value(1))
                .andExpect(jsonPath("$.porEstado[6].estado").value("EXPIRADA"))
                .andExpect(jsonPath("$.porEstado[6].cantidad").value(0))
                // Origen.
                .andExpect(jsonPath("$.porOrigen", hasSize(2)))
                .andExpect(jsonPath("$.porOrigen[0].origen").value("ADMIN"))
                .andExpect(jsonPath("$.porOrigen[0].cantidad").value(2))
                .andExpect(jsonPath("$.porOrigen[1].origen").value("PUBLICA"))
                .andExpect(jsonPath("$.porOrigen[1].cantidad").value(4))
                // Demanda por día de semana y por hora local.
                .andExpect(jsonPath("$.porDiaSemana", hasSize(7)))
                .andExpect(jsonPath("$.porDiaSemana[0].dia").value("LUN"))
                .andExpect(jsonPath("$.porDiaSemana[0].citas").value(3))
                .andExpect(jsonPath("$.porDiaSemana[1].dia").value("MAR"))
                .andExpect(jsonPath("$.porDiaSemana[1].citas").value(3))
                .andExpect(jsonPath("$.porDiaSemana[2].citas").value(0))
                .andExpect(jsonPath("$.porHora", hasSize(6)))
                .andExpect(jsonPath("$.porHora[0].hora").value("00:00"))
                .andExpect(jsonPath("$.porHora[0].citas").value(1))
                .andExpect(jsonPath("$.porHora[1].hora").value("10:00"))
                .andExpect(jsonPath("$.porHora[2].hora").value("11:00"))
                .andExpect(jsonPath("$.porHora[3].hora").value("12:00"))
                .andExpect(jsonPath("$.porHora[4].hora").value("15:00"))
                .andExpect(jsonPath("$.porHora[5].hora").value("23:00"))
                .andExpect(jsonPath("$.porHora[5].citas").value(1))
                // Top clientes: Ana completa 2 (25 + 22) porque ya tenía una cita completada el 20.
                .andExpect(jsonPath("$.topClientes", hasSize(2)))
                .andExpect(jsonPath("$.topClientes[0].nombre").value("Ana Torres"))
                .andExpect(jsonPath("$.topClientes[0].completadas").value(2))
                .andExpect(jsonPath("$.topClientes[0].ingresos").value(47.0))
                .andExpect(jsonPath("$.topClientes[1].nombre").value("Luis Perez"))
                .andExpect(jsonPath("$.topClientes[1].completadas").value(1))
                .andExpect(jsonPath("$.topClientes[1].ingresos").value(30.0));

        // Aislamiento: el dueño del otro negocio solo ve su propia cita.
        SesionPrueba sesionOtra = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@otra.pe", "OtraClave2026!");
        mockMvc.perform(get("/api/admin/estadisticas")
                        .param("desde", "2026-12-21")
                        .param("hasta", "2026-12-22")
                        .session(sesionOtra.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resumen.citasTotales").value(1))
                .andExpect(jsonPath("$.resumen.serviciosCompletados").value(1))
                .andExpect(jsonPath("$.resumen.ingresosTotales").value(50.0))
                .andExpect(jsonPath("$.resumen.clientesAtendidos").value(1))
                .andExpect(jsonPath("$.resumen.clientesNuevos").value(1))
                .andExpect(jsonPath("$.porBarbero", hasSize(1)))
                .andExpect(jsonPath("$.porBarbero[0].barberoNombre").value("Otro Barbero"))
                .andExpect(jsonPath("$.fidelidad.visitasRegistradas").value(1))
                .andExpect(jsonPath("$.fidelidad.sellosOtorgados").value(1));
    }

    @Test
    void validaRangoYPorDefectoUsaMesEnCursoEnHoraLocal() throws Exception {
        SesionPrueba sesion = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");

        // Sin parámetros: 1 del mes hasta "hoy" en Lima (24/12), aunque en UTC ya sea 25/12.
        mockMvc.perform(get("/api/admin/estadisticas").session(sesion.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.desde").value("2026-12-01"))
                .andExpect(jsonPath("$.hasta").value("2026-12-24"))
                .andExpect(jsonPath("$.zonaHoraria").value("America/Lima"))
                .andExpect(jsonPath("$.serieDiaria", hasSize(24)))
                .andExpect(jsonPath("$.serieDiaria[0].fecha").value("2026-12-01"))
                .andExpect(jsonPath("$.serieDiaria[23].fecha").value("2026-12-24"))
                .andExpect(jsonPath("$.resumen.citasTotales").value(0))
                .andExpect(jsonPath("$.resumen.ingresosTotales").value(0.0))
                .andExpect(jsonPath("$.resumen.ticketPromedio").value(0.0))
                .andExpect(jsonPath("$.resumen.clientesAtendidos").value(0))
                .andExpect(jsonPath("$.porServicio", hasSize(0)))
                .andExpect(jsonPath("$.porBarbero", hasSize(0)))
                .andExpect(jsonPath("$.topClientes", hasSize(0)))
                .andExpect(jsonPath("$.porHora", hasSize(0)));

        // desde posterior a hasta.
        mockMvc.perform(get("/api/admin/estadisticas")
                        .param("desde", "2026-12-22")
                        .param("hasta", "2026-12-21")
                        .session(sesion.sesion()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensaje")
                        .value("La fecha desde no puede ser posterior a la fecha hasta"));

        // Solo uno de los dos parámetros.
        mockMvc.perform(get("/api/admin/estadisticas")
                        .param("desde", "2026-12-01")
                        .session(sesion.sesion()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensaje").value("Debes indicar desde y hasta juntos"));
        mockMvc.perform(get("/api/admin/estadisticas")
                        .param("hasta", "2026-12-24")
                        .session(sesion.sesion()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensaje").value("Debes indicar desde y hasta juntos"));

        // Rango de 366 días exactos permitido; 367 rechazado.
        mockMvc.perform(get("/api/admin/estadisticas")
                        .param("desde", "2024-01-01")
                        .param("hasta", "2024-12-31")
                        .session(sesion.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.serieDiaria", hasSize(366)));
        mockMvc.perform(get("/api/admin/estadisticas")
                        .param("desde", "2024-01-01")
                        .param("hasta", "2025-01-01")
                        .session(sesion.sesion()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensaje").value("El rango de fechas no puede superar 366 días"));

        // Un solo día.
        mockMvc.perform(get("/api/admin/estadisticas")
                        .param("desde", "2026-12-21")
                        .param("hasta", "2026-12-21")
                        .session(sesion.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.serieDiaria", hasSize(1)))
                .andExpect(jsonPath("$.serieDiaria[0].fecha").value("2026-12-21"));

        // Formato de fecha inválido.
        mockMvc.perform(get("/api/admin/estadisticas")
                        .param("desde", "21-12-2026")
                        .param("hasta", "2026-12-22")
                        .session(sesion.sesion()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensaje").value("Solicitud inválida"));
    }

    @Test
    void soloElDuenoPuedeVerEstadisticas() throws Exception {
        // Sin sesión: 401.
        mockMvc.perform(get("/api/admin/estadisticas"))
                .andExpect(status().isUnauthorized());

        // Barbero autenticado: 403.
        SesionPrueba sesionBarbero = ApiPruebaSoporte.iniciarSesion(
                mockMvc, "leo@brooklyn.pe", "Barbero2026!");
        mockMvc.perform(get("/api/admin/estadisticas").session(sesionBarbero.sesion()))
                .andExpect(status().isForbidden());

        // Dueño autenticado: 200.
        SesionPrueba sesionDueno = ApiPruebaSoporte.iniciarSesion(
                mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");
        mockMvc.perform(get("/api/admin/estadisticas").session(sesionDueno.sesion()))
                .andExpect(status().isOk());
    }
}
