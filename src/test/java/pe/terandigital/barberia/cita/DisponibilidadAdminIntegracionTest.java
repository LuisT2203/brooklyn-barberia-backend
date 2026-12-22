package pe.terandigital.barberia.cita;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.model.Bloqueo;
import pe.terandigital.barberia.model.HorarioBarbero;
import pe.terandigital.barberia.model.HorarioNegocio;
import pe.terandigital.barberia.util.TiempoNegocio;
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
 * Disponibilidad para cita manual del dueño: usa horarios, bloqueos y citas activas reales; ignora
 * antelación mínima y horizonte; respeta granularidad 15/30/60; excluye horas pasadas; valida
 * servicio/barbero/habilitación y permisos.
 */
@SpringBootTest
@AutoConfigureMockMvc
class DisponibilidadAdminIntegracionTest extends BaseIntegracionTest {

    /** Lunes 2026-12-21 10:10 en Lima (UTC-5). */
    private static final Instant AHORA = Instant.parse("2026-12-21T15:10:00Z");
    private static final ZoneId LIMA = ZoneId.of("America/Lima");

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

    private record Base(
            Negocio negocio,
            Barbero leo,
            Barbero dani,
            Servicio corte,
            Servicio fade,
            Servicio inactivo,
            Barbero inactivoBarbero,
            Cliente cliente) {
    }

    private Base prepararBase() {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocio);
        Barbero leo = guardarBarbero(negocio, "Leo", true, 1);
        Barbero dani = guardarBarbero(negocio, "Dani", true, 2);
        guardarUsuarioBarbero(negocio, leo, "leo@brooklyn.pe", "Barbero2026!", true);
        Servicio corte = guardarServicio(negocio, "Corte clásico", "25.00", 30, 1, true);
        Servicio fade = guardarServicio(negocio, "Corte fade", "30.00", 40, 2, true);
        Servicio inactivo = guardarServicio(negocio, "Servicio viejo", "15.00", 20, 3, false);
        Barbero inactivoBarbero = guardarBarbero(negocio, "Inactivo", false, 3);
        asignarDirecto(corte.getId(), leo.getId());
        asignarDirecto(fade.getId(), leo.getId());
        asignarDirecto(inactivo.getId(), leo.getId());
        asignarDirecto(corte.getId(), inactivoBarbero.getId());
        Cliente cliente = guardarCliente(negocio, "Juan P.", "900000001");
        return new Base(negocio, leo, dani, corte, fade, inactivo, inactivoBarbero, cliente);
    }

    private void tramoNegocio(Negocio negocio, int dia, int hInicio, int mInicio, int hFin, int mFin) {
        horarioNegocioRepository.save(new HorarioNegocio(
                negocio, dia, LocalTime.of(hInicio, mInicio), LocalTime.of(hFin, mFin)));
    }

    private void tramoBarbero(Negocio negocio, Barbero barbero, int dia, int hInicio, int mInicio, int hFin, int mFin) {
        horarioBarberoRepository.save(new HorarioBarbero(
                negocio, barbero, dia, LocalTime.of(hInicio, mInicio), LocalTime.of(hFin, mFin)));
    }

    private void bloqueo(Negocio negocio, Barbero barbero, LocalDateTime inicio, LocalDateTime fin) {
        bloqueoRepository.save(new Bloqueo(
                negocio,
                barbero,
                TiempoNegocio.aUtc(inicio, LIMA),
                TiempoNegocio.aUtc(fin, LIMA),
                "Bloqueo de prueba"));
    }

    private MvcResult pedir(SesionPrueba sesion, String fecha, Long servicioId, Long barberoId) throws Exception {
        var request = get("/api/admin/disponibilidad").session(sesion.sesion());
        if (fecha != null) {
            request.param("fecha", fecha);
        }
        if (servicioId != null) {
            request.param("servicioId", servicioId.toString());
        }
        if (barberoId != null) {
            request.param("barberoId", barberoId.toString());
        }
        return mockMvc.perform(request).andReturn();
    }

    @Test
    void calculaHorasConHorariosBloqueosYCitasActivas() throws Exception {
        Base b = prepararBase();
        // Negocio lunes 10–13 y 15–18; Leo lunes 10–12 y 15–17.
        tramoNegocio(b.negocio(), 1, 10, 0, 13, 0);
        tramoNegocio(b.negocio(), 1, 15, 0, 18, 0);
        tramoBarbero(b.negocio(), b.leo(), 1, 10, 0, 12, 0);
        tramoBarbero(b.negocio(), b.leo(), 1, 15, 0, 17, 0);
        // Bloqueos: negocio 11:00–11:30, Leo 15:30–16:00, Dani 10:30–11:00 (no afecta a Leo).
        bloqueo(b.negocio(), null, LocalDateTime.of(2026, 12, 21, 11, 0), LocalDateTime.of(2026, 12, 21, 11, 30));
        bloqueo(b.negocio(), b.leo(), LocalDateTime.of(2026, 12, 21, 15, 30), LocalDateTime.of(2026, 12, 21, 16, 0));
        bloqueo(b.negocio(), b.dani(), LocalDateTime.of(2026, 12, 21, 10, 30), LocalDateTime.of(2026, 12, 21, 11, 0));

        // Citas de Leo: activa 10:30–11:00; terminales 16:00–16:30 (COMPLETADA) y 16:30–17:00 (CANCELADA).
        Cita activa = guardarCita(b.negocio(), b.cliente(), b.leo(), b.corte(),
                LocalDateTime.of(2026, 12, 21, 10, 30), EstadoCita.CONFIRMADA);
        Cita completada = guardarCita(b.negocio(), b.cliente(), b.leo(), b.corte(),
                LocalDateTime.of(2026, 12, 21, 16, 0), EstadoCita.COMPLETADA);
        guardarCita(b.negocio(), b.cliente(), b.leo(), b.corte(),
                LocalDateTime.of(2026, 12, 21, 16, 30), EstadoCita.CANCELADA);
        // Cita activa de Dani en 10:30–11:00 no debe afectar la disponibilidad de Leo.
        guardarCita(b.negocio(), b.cliente(), b.dani(), b.corte(),
                LocalDateTime.of(2026, 12, 21, 10, 30), EstadoCita.CONFIRMADA);

        SesionPrueba sesion = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");
        MvcResult r = pedir(sesion, "2026-12-21", b.corte().getId(), b.leo().getId());
        assertEquals(200, r.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(r));
        assertEquals("2026-12-21", ApiPruebaSoporte.json(r, "$.fecha"));
        assertEquals(4, ((java.util.List<?>) ApiPruebaSoporte.jsonCrudo(r, "$.horas")).size(), ApiPruebaSoporte.cuerpo(r));
        assertEquals("11:30", ApiPruebaSoporte.json(r, "$.horas[0]"));
        assertEquals("15:00", ApiPruebaSoporte.json(r, "$.horas[1]"));
        assertEquals("16:00", ApiPruebaSoporte.json(r, "$.horas[2]"));
        assertEquals("16:30", ApiPruebaSoporte.json(r, "$.horas[3]"));

        // Una cita PENDIENTE en 11:30–12:00 ocupa el horario: desaparece 11:30.
        Cita pendiente = guardarCita(b.negocio(), b.cliente(), b.leo(), b.corte(),
                LocalDateTime.of(2026, 12, 21, 11, 30), EstadoCita.PENDIENTE);
        MvcResult r2 = pedir(sesion, "2026-12-21", b.corte().getId(), b.leo().getId());
        assertEquals(3, ((java.util.List<?>) ApiPruebaSoporte.jsonCrudo(r2, "$.horas")).size());
        assertEquals("15:00", ApiPruebaSoporte.json(r2, "$.horas[0]"));

        // Una cita EN_ATENCION en 15:00–15:30 también ocupa: desaparece 15:00.
        guardarCita(b.negocio(), b.cliente(), b.leo(), b.corte(),
                LocalDateTime.of(2026, 12, 21, 15, 0), EstadoCita.EN_ATENCION);
        MvcResult r3 = pedir(sesion, "2026-12-21", b.corte().getId(), b.leo().getId());
        assertEquals(2, ((java.util.List<?>) ApiPruebaSoporte.jsonCrudo(r3, "$.horas")).size());
        assertEquals("16:00", ApiPruebaSoporte.json(r3, "$.horas[0]"));
        assertEquals("16:30", ApiPruebaSoporte.json(r3, "$.horas[1]"));

        // Si cancelamos la activa 10:30, reaparece 10:30 (siempre que sea >= ahora 10:10).
        activa.setEstado(EstadoCita.CANCELADA);
        citaRepository.saveAndFlush(activa);
        MvcResult r4 = pedir(sesion, "2026-12-21", b.corte().getId(), b.leo().getId());
        assertEquals("10:30", ApiPruebaSoporte.json(r4, "$.horas[0]"));

        // Servicio de 40 min (corte fade) con la misma agenda: cambian los inicios viables.
        // Libres: 10:00–11:00 (40min entra 10:30? 10:30–11:10 cruza 11:00 → no; gran 30: 10:00 (<ahora), 10:30 no cabe),
        // 11:30–12:00 (40 min no cabe), 15:00–15:30 no cabe, 16:00–17:00 → 16:00 (hasta 16:40) sí; 16:30 no.
        MvcResult r5 = pedir(sesion, "2026-12-21", b.fade().getId(), b.leo().getId());
        assertEquals(200, r5.getResponse().getStatus());
        assertEquals(1, ((java.util.List<?>) ApiPruebaSoporte.jsonCrudo(r5, "$.horas")).size(), ApiPruebaSoporte.cuerpo(r5));
        assertEquals("16:00", ApiPruebaSoporte.json(r5, "$.horas[0]"));

        // Cita terminal COMPLETADA no ocupa: si la paso a CONFIRMADA, 16:00 desaparece.
        completada.setEstado(EstadoCita.CONFIRMADA);
        citaRepository.saveAndFlush(completada);
        MvcResult r6 = pedir(sesion, "2026-12-21", b.corte().getId(), b.leo().getId());
        assertEquals(2, ((java.util.List<?>) ApiPruebaSoporte.jsonCrudo(r6, "$.horas")).size(), ApiPruebaSoporte.cuerpo(r6));
        assertEquals("10:30", ApiPruebaSoporte.json(r6, "$.horas[0]"));
        assertEquals("16:30", ApiPruebaSoporte.json(r6, "$.horas[1]"));
        assertEquals(0, ((java.util.List<?>) ApiPruebaSoporte.jsonCrudo(
                pedir(sesion, "2026-12-21", b.fade().getId(), b.leo().getId()), "$.horas")).size());
        assertEquals(EstadoCita.PENDIENTE, citaRepository.findById(pendiente.getId()).orElseThrow().getEstado());
    }

    @Test
    void ignoraAntelacionYHorizonteYRespetaGranularidad() throws Exception {
        Base b = prepararBase();
        // Lunes 10–12 negocio y Leo; martes cerrado.
        tramoNegocio(b.negocio(), 1, 10, 0, 12, 0);
        tramoBarbero(b.negocio(), b.leo(), 1, 10, 0, 12, 0);
        // Reglas estrictas para reservas públicas: el admin debe ignorarlas.
        b.negocio().setAntelacionMinimaMin(600);
        b.negocio().setHorizonteDias(1);
        b.negocio().setGranularidadMin(30);
        negocioRepository.saveAndFlush(b.negocio());

        SesionPrueba sesion = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");

        // Gran 30, ahora 10:10: 10:00 ya pasó; 10:30, 11:00 y 11:30 (fin 12:00) entran.
        // Se ignoran antelación 600 (10:30 se ofrece igual) y no hay horizonte para el admin.
        MvcResult r = pedir(sesion, "2026-12-21", b.corte().getId(), b.leo().getId());
        assertEquals(200, r.getResponse().getStatus());
        assertEquals(3, ((java.util.List<?>) ApiPruebaSoporte.jsonCrudo(r, "$.horas")).size(), ApiPruebaSoporte.cuerpo(r));
        assertEquals("10:30", ApiPruebaSoporte.json(r, "$.horas[0]"));
        assertEquals("11:00", ApiPruebaSoporte.json(r, "$.horas[1]"));
        assertEquals("11:30", ApiPruebaSoporte.json(r, "$.horas[2]"));

        // Gran 15: 10:15, 10:30, 10:45, 11:00, 11:15, 11:30.
        b.negocio().setGranularidadMin(15);
        negocioRepository.saveAndFlush(b.negocio());
        MvcResult r15 = pedir(sesion, "2026-12-21", b.corte().getId(), b.leo().getId());
        assertEquals(6, ((java.util.List<?>) ApiPruebaSoporte.jsonCrudo(r15, "$.horas")).size(), ApiPruebaSoporte.cuerpo(r15));
        assertEquals("10:15", ApiPruebaSoporte.json(r15, "$.horas[0]"));
        assertEquals("11:30", ApiPruebaSoporte.json(r15, "$.horas[5]"));

        // Gran 60: alineado a horas exactas: solo 11:00 (10:00 pasó y 12:00 no entra).
        b.negocio().setGranularidadMin(60);
        negocioRepository.saveAndFlush(b.negocio());
        MvcResult r60 = pedir(sesion, "2026-12-21", b.corte().getId(), b.leo().getId());
        assertEquals(1, ((java.util.List<?>) ApiPruebaSoporte.jsonCrudo(r60, "$.horas")).size(), ApiPruebaSoporte.cuerpo(r60));
        assertEquals("11:00", ApiPruebaSoporte.json(r60, "$.horas[0]"));

        // Sin horizonte: lunes 2027-06-21 (seis meses después, mucho más allá de horizonteDias=1).
        b.negocio().setGranularidadMin(30);
        negocioRepository.saveAndFlush(b.negocio());
        MvcResult lejano = pedir(sesion, "2027-06-21", b.corte().getId(), b.leo().getId());
        assertEquals(200, lejano.getResponse().getStatus());
        assertEquals(4, ((java.util.List<?>) ApiPruebaSoporte.jsonCrudo(lejano, "$.horas")).size(), ApiPruebaSoporte.cuerpo(lejano));
        assertEquals("10:00", ApiPruebaSoporte.json(lejano, "$.horas[0]"));
        assertEquals("11:30", ApiPruebaSoporte.json(lejano, "$.horas[3]"));

        // Fecha pasada (domingo 20) o día cerrado (martes 22) → lista vacía, 200.
        MvcResult pasado = pedir(sesion, "2026-12-20", b.corte().getId(), b.leo().getId());
        assertEquals(200, pasado.getResponse().getStatus());
        assertEquals(0, ((java.util.List<?>) ApiPruebaSoporte.jsonCrudo(pasado, "$.horas")).size());
        MvcResult cerrado = pedir(sesion, "2026-12-22", b.corte().getId(), b.leo().getId());
        assertEquals(200, cerrado.getResponse().getStatus());
        assertEquals(0, ((java.util.List<?>) ApiPruebaSoporte.jsonCrudo(cerrado, "$.horas")).size());

        // Bloqueo de todo el negocio que cubre las horas del martes 22 → vacío.
        tramoNegocio(b.negocio(), 2, 10, 0, 13, 0);
        tramoBarbero(b.negocio(), b.leo(), 2, 10, 0, 13, 0);
        bloqueo(b.negocio(), null, LocalDateTime.of(2026, 12, 22, 10, 0), LocalDateTime.of(2026, 12, 22, 13, 0));
        MvcResult bloqueado = pedir(sesion, "2026-12-22", b.corte().getId(), b.leo().getId());
        assertEquals(200, bloqueado.getResponse().getStatus());
        assertEquals(0, ((java.util.List<?>) ApiPruebaSoporte.jsonCrudo(bloqueado, "$.horas")).size());
    }

    @Test
    void validaParametrosServicioBarberoHabilitacionYPermisos() throws Exception {
        Base b = prepararBase();
        tramoNegocio(b.negocio(), 1, 10, 0, 20, 0);
        tramoBarbero(b.negocio(), b.leo(), 1, 10, 0, 20, 0);

        Negocio negocioB = guardarNegocio("otra", "Otra Barbería");
        guardarAdmin(negocioB, "admin@otra.pe", "OtraClave2026!", "Admin B", RolUsuario.DUENO, true);
        Barbero santi = guardarBarbero(negocioB, "Santi", true, 1);
        Servicio otroServicio = guardarServicio(negocioB, "Corte B", "20.00", 30, 1, true);

        SesionPrueba sesion = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");

        // Parámetros obligatorios: faltantes → 400 con mensaje claro.
        MvcResult sinNada = pedir(sesion, null, null, null);
        assertEquals(400, sinNada.getResponse().getStatus());
        assertEquals("Los parámetros fecha, servicioId y barberoId son obligatorios",
                ApiPruebaSoporte.json(sinNada, "$.mensaje"));
        assertEquals(400, pedir(sesion, null, b.corte().getId(), b.leo().getId()).getResponse().getStatus());
        assertEquals(400, pedir(sesion, "2026-12-21", null, b.leo().getId()).getResponse().getStatus());
        assertEquals(400, pedir(sesion, "2026-12-21", b.corte().getId(), null).getResponse().getStatus());

        // Fecha con formato inválido → 400.
        MvcResult fechaMala = pedir(sesion, "21-12-2026", b.corte().getId(), b.leo().getId());
        assertEquals(400, fechaMala.getResponse().getStatus());
        assertEquals("Solicitud inválida", ApiPruebaSoporte.json(fechaMala, "$.mensaje"));

        // Servicio inexistente / de otro negocio → 404.
        for (Long servicioId : new Long[] {999999L, otroServicio.getId()}) {
            MvcResult r = pedir(sesion, "2026-12-21", servicioId, b.leo().getId());
            assertEquals(404, r.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(r));
            assertEquals("Servicio no encontrado", ApiPruebaSoporte.json(r, "$.mensaje"));
        }
        // Barbero inexistente / de otro negocio → 404.
        for (Long barberoId : new Long[] {999999L, santi.getId()}) {
            MvcResult r = pedir(sesion, "2026-12-21", b.corte().getId(), barberoId);
            assertEquals(404, r.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(r));
            assertEquals("Barbero no encontrado", ApiPruebaSoporte.json(r, "$.mensaje"));
        }
        // Servicio inactivo → 400.
        MvcResult servInactivo = pedir(sesion, "2026-12-21", b.inactivo().getId(), b.leo().getId());
        assertEquals(400, servInactivo.getResponse().getStatus());
        assertEquals("El servicio no está activo", ApiPruebaSoporte.json(servInactivo, "$.mensaje"));
        // Barbero inactivo → 400.
        MvcResult barbInactivo = pedir(sesion, "2026-12-21", b.corte().getId(), b.inactivoBarbero().getId());
        assertEquals(400, barbInactivo.getResponse().getStatus());
        assertEquals("El barbero no está activo", ApiPruebaSoporte.json(barbInactivo, "$.mensaje"));
        // Barbero no habilitado para el servicio → 400.
        MvcResult noHabilitado = pedir(sesion, "2026-12-21", b.corte().getId(), b.dani().getId());
        assertEquals(400, noHabilitado.getResponse().getStatus());
        assertEquals("El barbero no realiza este servicio", ApiPruebaSoporte.json(noHabilitado, "$.mensaje"));

        // Permisos: BARBERO → 403; sin sesión → 401.
        SesionPrueba sesionLeo = ApiPruebaSoporte.iniciarSesion(mockMvc, "leo@brooklyn.pe", "Barbero2026!");
        mockMvc.perform(get("/api/admin/disponibilidad")
                        .param("fecha", "2026-12-21")
                        .param("servicioId", b.corte().getId().toString())
                        .param("barberoId", b.leo().getId().toString())
                        .session(sesionLeo.sesion()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.mensaje").value("Acceso denegado"));
        mockMvc.perform(get("/api/admin/disponibilidad")
                        .param("fecha", "2026-12-21")
                        .param("servicioId", b.corte().getId().toString())
                        .param("barberoId", b.leo().getId().toString()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.mensaje").value("No autenticado"));

        // Caso válido final con la granularidad por defecto (30): 10:00 pasó (ahora 10:10).
        MvcResult valido = pedir(sesion, "2026-12-21", b.corte().getId(), b.leo().getId());
        assertEquals(200, valido.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(valido));
        assertEquals("10:30", ApiPruebaSoporte.json(valido, "$.horas[0]"));
        assertEquals(19, ((java.util.List<?>) ApiPruebaSoporte.jsonCrudo(valido, "$.horas")).size());
    }
}
