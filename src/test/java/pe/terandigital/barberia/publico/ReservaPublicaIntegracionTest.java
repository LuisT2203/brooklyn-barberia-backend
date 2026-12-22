package pe.terandigital.barberia.publico;

import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.model.Bloqueo;
import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.model.EstadoCita;
import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.exception.ConflictoConCodigoException;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.RelojMutableConfig;

import pe.terandigital.barberia.dto.CitaPublicaCreadaResponse;
import pe.terandigital.barberia.dto.CrearReservaPublicaRequest;
import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.model.Servicio;
import pe.terandigital.barberia.service.ReservaPublicaService;
/**
 * Alta de reserva pública (CU-01): caso feliz, reutilización de cliente y consentimiento,
 * validaciones de entrada y negocio, bloqueo, reglas de horario, tope por teléfono y
 * concurrencia real (mismo horario y mismo teléfono en distintos barberos).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(RelojMutableConfig.class)
class ReservaPublicaIntegracionTest extends PublicoBaseIntegracionTest {

    @Autowired
    private ReservaPublicaService reservaPublicaService;

    private void esperarError(MvcResult resultado, int estado, String codigo, String parteMensaje)
            throws Exception {
        assertEquals(estado, resultado.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(resultado));
        String mensaje = ApiPruebaSoporte.json(resultado, "$.mensaje");
        if (parteMensaje != null) {
            assertTrue(mensaje.contains(parteMensaje), "Mensaje inesperado: " + mensaje);
        }
        if (codigo != null) {
            assertEquals(codigo, ApiPruebaSoporte.json(resultado, "$.codigo"));
        }
    }

    @Test
    void crearReservaFelizCreaPendientePublicaConTokenRetencionSnapshotsYAuditoria() throws Exception {
        MvcResult resultado = mockMvc.perform(postJsonPublico(
                        "/api/publico/b/brooklyn/citas",
                        jsonReserva(corte.getId(), leo.getId(), "2026-12-21T12:00",
                                "  Ana   Pérez ", "987 654 321", true)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.estado").value("PENDIENTE"))
                .andExpect(jsonPath("$.retencionHasta").value("2026-12-21T10:25"))
                .andExpect(jsonPath("$.inicio").value("2026-12-21T12:00"))
                .andExpect(jsonPath("$.fin").value("2026-12-21T12:30"))
                .andExpect(jsonPath("$.servicioNombre").value("Corte clásico"))
                .andExpect(jsonPath("$.barberoNombre").value("Leo"))
                .andExpect(jsonPath("$.precio").value(25.0))
                .andExpect(jsonPath("$.duracionMin").value(30))
                .andExpect(jsonPath("$.clienteNombre").value("Ana Pérez"))
                .andExpect(jsonPath("$.negocio.slug").value("brooklyn"))
                .andExpect(jsonPath("$.negocio.nombre").value("Brooklyn Barbería 2.0"))
                .andExpect(jsonPath("$.negocio.direccion")
                        .value("Jr. Castilla 893, Magdalena del Mar, Lima"))
                .andExpect(jsonPath("$.negocio.telefono").value("+51912559429"))
                .andExpect(jsonPath("$.tarjetaToken").isNotEmpty())
                .andExpect(jsonPath("$.id").doesNotExist())
                .andExpect(jsonPath("$.clienteId").doesNotExist())
                .andExpect(jsonPath("$.barberoId").doesNotExist())
                .andExpect(jsonPath("$.servicioId").doesNotExist())
                .andReturn();

        String cuerpo = ApiPruebaSoporte.cuerpo(resultado);
        String token = ApiPruebaSoporte.json(resultado, "$.gestionToken");
        assertTrue(token.matches("^[A-Za-z0-9_-]{43}$"), "token base64url de 43 chars: " + token);
        assertTrue(!cuerpo.contains("987654321") && !cuerpo.contains("987 654 321"),
                "la respuesta no debe exponer el teléfono");

        Long citaId = idUltimaCita();
        assertEquals(EstadoCita.PENDIENTE.name(), jdbcTemplate.queryForObject(
                "SELECT estado FROM cita WHERE id = ?", String.class, citaId));
        assertEquals("PUBLICA", jdbcTemplate.queryForObject(
                "SELECT origen FROM cita WHERE id = ?", String.class, citaId));
        assertEquals(token, jdbcTemplate.queryForObject(
                "SELECT gestion_token FROM cita WHERE id = ?", String.class, citaId));
        assertEquals("Corte clásico", jdbcTemplate.queryForObject(
                "SELECT servicio_nombre FROM cita WHERE id = ?", String.class, citaId));
        assertEquals(0, new java.math.BigDecimal("25.00").compareTo(jdbcTemplate.queryForObject(
                "SELECT precio FROM cita WHERE id = ?", java.math.BigDecimal.class, citaId)));
        assertEquals(30, jdbcTemplate.queryForObject(
                "SELECT duracion_min FROM cita WHERE id = ?", Integer.class, citaId));
        // 12:00 Lima = 17:00 UTC; 12:30 Lima = 17:30 UTC; retención 10:25 Lima = 15:25 UTC.
        assertEquals(LocalDateTime.of(2026, 12, 21, 17, 0, 0), jdbcTemplate.queryForObject(
                "SELECT inicio FROM cita WHERE id = ?", LocalDateTime.class, citaId));
        assertEquals(LocalDateTime.of(2026, 12, 21, 17, 30, 0), jdbcTemplate.queryForObject(
                "SELECT fin FROM cita WHERE id = ?", LocalDateTime.class, citaId));
        assertEquals(LocalDateTime.of(2026, 12, 21, 15, 25, 0), jdbcTemplate.queryForObject(
                "SELECT retencion_hasta FROM cita WHERE id = ?", LocalDateTime.class, citaId));

        // Cliente nuevo con consentimiento y teléfono normalizado.
        assertEquals("+51987654321", jdbcTemplate.queryForObject(
                "SELECT telefono_e164 FROM cliente WHERE nombre = 'Ana Pérez'", String.class));
        assertEquals(LocalDateTime.of(2026, 12, 21, 15, 10, 0), jdbcTemplate.queryForObject(
                "SELECT acepta_datos_en FROM cliente WHERE nombre = 'Ana Pérez'", LocalDateTime.class));

        // Auditoría pública con usuario NULL.
        assertEquals("cita.crear_publica", jdbcTemplate.queryForObject(
                "SELECT accion FROM auditoria WHERE entidad = 'cita' AND entidad_id = ?",
                String.class, citaId));
        assertNull(jdbcTemplate.queryForObject(
                "SELECT usuario_id FROM auditoria WHERE entidad = 'cita' AND entidad_id = ?",
                Long.class, citaId));
        String datosJson = jdbcTemplate.queryForObject(
                "SELECT datos_json FROM auditoria WHERE entidad = 'cita' AND entidad_id = ?",
                String.class, citaId);
        assertEquals(false, datosJson.contains(token), "la auditoría no guarda el token");
        assertEquals(false, datosJson.contains("987654321"), "la auditoría no guarda el teléfono");

        // El horario queda ocupado en la disponibilidad pública y en la del dueño.
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/api/publico/b/brooklyn/disponibilidad")
                        .param("fecha", "2026-12-21")
                        .param("servicioId", corte.getId().toString())
                        .param("barberoId", leo.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.horas", not(org.hamcrest.Matchers.hasItem("12:00"))));
    }

    @Test
    void reutilizaClienteExistenteCompletaConsentimientoYNoPisaNombreNiFechaPrevia() throws Exception {
        Cliente existente = guardarCliente(negocio, "Juan P.", "900000001");
        // Limpiar consentimiento para simular un cliente creado por el panel antes de la V5.
        jdbcTemplate.update("UPDATE cliente SET acepta_datos_en = NULL WHERE id = ?", existente.getId());

        mockMvc.perform(postJsonPublico(
                        "/api/publico/b/brooklyn/citas",
                        jsonReserva(corte.getId(), leo.getId(), "2026-12-21T12:00",
                                "Otro Nombre", "900 000 001", true)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.clienteNombre").value("Juan P."))
                .andExpect(jsonPath("$.gestionToken").isNotEmpty())
                .andExpect(jsonPath("$.tarjetaToken").doesNotExist());

        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM cliente WHERE negocio_id = ? AND telefono_e164 = '+51900000001'",
                Integer.class, negocio.getId()));
        assertEquals("Juan P.", jdbcTemplate.queryForObject(
                "SELECT nombre FROM cliente WHERE id = ?", String.class, existente.getId()));
        assertEquals(LocalDateTime.of(2026, 12, 21, 15, 10, 0), jdbcTemplate.queryForObject(
                "SELECT acepta_datos_en FROM cliente WHERE id = ?", LocalDateTime.class, existente.getId()));

        // Si ya tenía consentimiento, una nueva reserva no pisa la fecha original.
        jdbcTemplate.update(
                "UPDATE cliente SET acepta_datos_en = '2026-12-20 10:00:00' WHERE id = ?", existente.getId());
        negocio.setMaxCitasActivasTelefono(2);
        negocioRepository.saveAndFlush(negocio);
        mockMvc.perform(postJsonPublico(
                        "/api/publico/b/brooklyn/citas",
                        jsonReserva(corte.getId(), dani.getId(), "2026-12-21T12:30",
                                "Otro Nombre", "900000001", true)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.clienteNombre").value("Juan P."));

        assertEquals(LocalDateTime.of(2026, 12, 20, 10, 0, 0), jdbcTemplate.queryForObject(
                "SELECT acepta_datos_en FROM cliente WHERE id = ?", LocalDateTime.class, existente.getId()));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM cliente WHERE negocio_id = ? AND telefono_e164 = '+51900000001'",
                Integer.class, negocio.getId()));
    }

    @Test
    void rechazaConsentimientoTelefonoNombreYcamposObligatoriosInvalidos() throws Exception {
        esperarError(reservar(corte.getId(), leo.getId(), "2026-12-21T12:00", "Ana", "987654321", false),
                400, null, "datos personales");
        esperarError(reservar(corte.getId(), leo.getId(), "2026-12-21T12:00", "Ana", "987654321", null),
                400, null, "datos personales");
        esperarError(reservar(corte.getId(), leo.getId(), "2026-12-21T12:00", "Ana", "12345", true),
                400, null, "celular peruano");
        esperarError(reservar(corte.getId(), leo.getId(), "2026-12-21T12:00", "Ana", "012345678", true),
                400, null, "celular peruano");
        esperarError(reservar(corte.getId(), leo.getId(), "2026-12-21T12:00", "   ", "987654321", true),
                400, null, "nombre");
        esperarError(reservar(corte.getId(), leo.getId(), "2026-12-21T12:00", "x".repeat(121), "987654321", true),
                400, null, "120");
        esperarError(reservar(null, leo.getId(), "2026-12-21T12:00", "Ana", "987654321", true),
                400, null, "obligatorios");
        esperarError(reservar(corte.getId(), leo.getId(), null, "Ana", "987654321", true),
                400, null, "obligatorios");

        // JSON mal formado / fecha mal formada → 400.
        MvcResult fechaMala = mockMvc.perform(postJsonPublico(
                        "/api/publico/b/brooklyn/citas",
                        "{\"servicioId\":1,\"barberoId\":1,\"inicio\":\"21/12/2026 12:00\","
                                + "\"nombre\":\"Ana\",\"telefono\":\"987654321\",\"aceptaDatos\":true}"))
                .andReturn();
        assertEquals(400, fechaMala.getResponse().getStatus());

        assertEquals(0, citaRepository.count());
        assertEquals(0, clienteRepository.count());
    }

    @Test
    void clienteBloqueadoSeRechazaSinRevelarDatos() throws Exception {
        Cliente bloqueado = guardarCliente(negocio, "Secreto Bloqueado", "900000002");
        bloqueado.bloquear(Instant.parse("2026-12-20T15:00:00Z"));
        clienteRepository.saveAndFlush(bloqueado);

        MvcResult resultado = reservarValida(
                corte.getId(), leo.getId(), "2026-12-21T12:00", "Nombre Nuevo", "900000002");
        esperarError(resultado, 409, "CLIENTE_NO_HABILITADO", "Escríbenos por WhatsApp");
        String mensaje = ApiPruebaSoporte.json(resultado, "$.mensaje");
        assertTrue(!mensaje.toLowerCase().contains("bloqueado"), "no debe revelar el bloqueo: " + mensaje);
        assertTrue(!mensaje.contains("Secreto"), "no debe revelar el nombre del cliente");
        assertEquals(0, citaRepository.count());
        assertEquals(1, clienteRepository.count());
    }

    @Test
    void validaAgendaActivaServicioBarberoHabilitacionYRecursosAjenos() throws Exception {
        negocio.setAgendaPublicaActiva(false);
        negocioRepository.saveAndFlush(negocio);
        esperarError(reservarValida(corte.getId(), leo.getId(), "2026-12-22T12:00", "Ana", "987654321"),
                409, "AGENDA_INACTIVA", "La agenda pública no está activa");
        negocio.setAgendaPublicaActiva(true);
        negocioRepository.saveAndFlush(negocio);

        esperarError(reservarValida(servicioInactivo.getId(), leo.getId(), "2026-12-22T12:00", "Ana", "987654321"),
                400, null, "El servicio no está activo");
        esperarError(reservarValida(corte.getId(), inactivo.getId(), "2026-12-22T12:00", "Ana", "987654321"),
                400, null, "El barbero no está activo");
        // Dani no está habilitado para Corte fade.
        esperarError(reservarValida(fade.getId(), dani.getId(), "2026-12-22T12:00", "Ana", "987654321"),
                400, null, "El barbero no realiza este servicio");
        esperarError(reservarValida(servicioOtro.getId(), leo.getId(), "2026-12-22T12:00", "Ana", "987654321"),
                404, null, "Servicio no encontrado");
        esperarError(reservarValida(corte.getId(), barberoOtro.getId(), "2026-12-22T12:00", "Ana", "987654321"),
                404, null, "Barbero no encontrado");

        MvcResult slugMalo = mockMvc.perform(postJsonPublico(
                        "/api/publico/b/no-existe/citas",
                        jsonReserva(corte.getId(), leo.getId(), "2026-12-22T12:00", "Ana", "987654321", true)))
                .andReturn();
        esperarError(slugMalo, 404, null, "Negocio no encontrado");

        assertEquals(0, citaRepository.count());
        assertEquals(0, clienteRepository.count());
    }

    @Test
    void rechazaHorasFueraDeReglasSinCrearCitasNiClientesHuerfanos() throws Exception {
        // Antelación mínima 60: a las 10:10, las 11:00 de hoy quedan fuera (mínimo 11:10).
        MvcResult temprano = reservarValida(corte.getId(), leo.getId(), "2026-12-21T11:00", "Ana", "987654321");
        esperarError(temprano, 409, "HORARIO_NO_DISPONIBLE", "60 minutos de anticipación");

        // Fuera de la grilla de 30 minutos.
        esperarError(reservarValida(corte.getId(), leo.getId(), "2026-12-21T12:15", "Ana", "987654321"),
                409, "HORARIO_NO_DISPONIBLE", "no está disponible");

        // Fuera de horario (cierra 21:00).
        esperarError(reservarValida(corte.getId(), leo.getId(), "2026-12-21T22:00", "Ana", "987654321"),
                409, "HORARIO_NO_DISPONIBLE", null);

        // Fuera del horizonte (hoy + 31).
        MvcResult horizonte = reservarValida(
                corte.getId(), leo.getId(), "2027-01-21T10:00", "Ana", "987654321");
        esperarError(horizonte, 409, "HORARIO_NO_DISPONIBLE", "30 días adelante");

        // Bloqueo del barbero 12:00–13:00.
        bloqueoRepository.save(new Bloqueo(negocio, leo,
                utc("2026-12-21T12:00"), utc("2026-12-21T13:00"), "Almuerzo"));
        esperarError(reservarValida(corte.getId(), leo.getId(), "2026-12-21T12:00", "Ana", "987654321"),
                409, "HORARIO_NO_DISPONIBLE", "no está disponible");

        // Horario ocupado por una cita activa (CONFIRMADA).
        Cliente otro = guardarCliente(negocio, "Otro Cliente", "900000003");
        Cita existente = guardarCita(negocio, otro, leo, corte,
                local("2026-12-21T14:00"), EstadoCita.CONFIRMADA);
        esperarError(reservarValida(corte.getId(), leo.getId(), "2026-12-21T14:00", "Ana", "987654321"),
                409, "HORARIO_NO_DISPONIBLE", "no está disponible");

        // Ningún intento fallido creó citas ni clientes huérfanos (solo la cita previa y su cliente).
        assertEquals(1, citaRepository.count());
        assertEquals(existente.getId(), idUltimaCita());
        assertEquals(1, clienteRepository.count());
        assertEquals(otro.getId(), clienteRepository.findAll().get(0).getId());
    }

    @Test
    void topeDeCitasActivasPorTelefonoSeCumpleYSeLiberaAlCancelarOConfigurar() throws Exception {
        // 10:00 en Lima: las 12:00 todavía caen dentro de la ventana de autogestión (2 h).
        reloj.fijar(Instant.parse("2026-12-21T15:00:00Z"));
        String telefono = "900000010";
        // 1ª reserva: 12:00 Leo.
        MvcResult primera = mockMvc.perform(postJsonPublico(
                        "/api/publico/b/brooklyn/citas",
                        jsonReserva(corte.getId(), leo.getId(), "2026-12-21T12:00", "Ana", telefono, true)))
                .andExpect(status().isCreated())
                .andReturn();
        String tokenPrimera = ApiPruebaSoporte.json(primera, "$.gestionToken");

        // 2ª reserva mismo teléfono en otro barbero (Dani) → 409 por tope (por defecto 1).
        esperarError(reservarValida(corte.getId(), dani.getId(), "2026-12-21T12:30", "Ana", telefono),
                409, "LIMITE_CITAS_ACTIVAS", "Ya tienes una cita activa");

        // Cancelar la primera libera el cupo.
        MvcResult cancelada = mockMvc.perform(postJsonPublico(
                        "/api/publico/citas/" + tokenPrimera + "/cancelar", "{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("CANCELADA"))
                .andReturn();
        assertEquals(200, cancelada.getResponse().getStatus());

        // Ahora sí puede reservar con Dani a las 12:30.
        MvcResult segunda = mockMvc.perform(postJsonPublico(
                        "/api/publico/b/brooklyn/citas",
                        jsonReserva(corte.getId(), dani.getId(), "2026-12-21T12:30", "Ana", telefono, true)))
                .andExpect(status().isCreated())
                .andReturn();
        assertEquals(201, segunda.getResponse().getStatus());

        // Tercera con tope 1 → 409.
        esperarError(reservarValida(corte.getId(), leo.getId(), "2026-12-21T13:00", "Ana", telefono),
                409, "LIMITE_CITAS_ACTIVAS", "Ya tienes una cita activa");

        // Tope configurable a 2: la tercera entra y la cuarta ya no.
        negocio.setMaxCitasActivasTelefono(2);
        negocioRepository.saveAndFlush(negocio);
        mockMvc.perform(postJsonPublico(
                        "/api/publico/b/brooklyn/citas",
                        jsonReserva(corte.getId(), leo.getId(), "2026-12-21T13:00", "Ana", telefono, true)))
                .andExpect(status().isCreated());
        esperarError(reservarValida(corte.getId(), leo.getId(), "2026-12-21T14:00", "Ana", telefono),
                409, "LIMITE_CITAS_ACTIVAS", "2 citas activas");

        // Una cita pasada (fin <= ahora) no cuenta para el tope (cliente con teléfono 900000011).
        Cliente conPasada = guardarCliente(negocio, "Cliente Pasado", "900000011");
        guardarCita(negocio, conPasada, leo, corte, local("2026-12-20T10:00"), EstadoCita.CONFIRMADA);
        // Una cita EN_ATENCION tampoco bloquea una nueva reserva (RN-05: solo PENDIENTE/CONFIRMADA).
        guardarCita(negocio, conPasada, dani, corte, local("2026-12-21T15:00"), EstadoCita.EN_ATENCION);
        mockMvc.perform(postJsonPublico(
                        "/api/publico/b/brooklyn/citas",
                        jsonReserva(corte.getId(), leo.getId(), "2026-12-21T16:00",
                                "Cliente Pasado", "900000011", true)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.clienteNombre").value("Cliente Pasado"));
    }

    @Test
    void concurrenciaMismoHorarioSoloUnaReservaGana() throws Exception {
        ExecutorService ejecutor = Executors.newFixedThreadPool(2);
        CountDownLatch listas = new CountDownLatch(2);
        CountDownLatch salida = new CountDownLatch(1);
        try {
            List<Future<Object>> futuros = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                final int n = i;
                futuros.add(ejecutor.submit(() -> {
                    listas.countDown();
                    salida.await(5, TimeUnit.SECONDS);
                    try {
                        return (Object) reservaPublicaService.crearReservaPublica(
                                "brooklyn",
                                new CrearReservaPublicaRequest(
                                        corte.getId(),
                                        leo.getId(),
                                        LocalDateTime.parse("2026-12-21T12:00"),
                                        "Concurrente " + n,
                                        "90000010" + n,
                                        true),
                                "ip-concurrente-" + n);
                    } catch (Exception ex) {
                        return (Object) ex;
                    }
                }));
            }
            assertTrue(listas.await(5, TimeUnit.SECONDS));
            salida.countDown();

            int exitos = 0;
            int conflictosHorario = 0;
            for (Future<Object> futuro : futuros) {
                Object resultado = futuro.get(20, TimeUnit.SECONDS);
                if (resultado instanceof CitaPublicaCreadaResponse creada) {
                    exitos++;
                    assertNotNull(creada.gestionToken());
                } else {
                    ConflictoConCodigoException conflicto =
                            assertInstanceOf(ConflictoConCodigoException.class, resultado);
                    assertEquals("HORARIO_NO_DISPONIBLE", conflicto.getCodigo());
                    conflictosHorario++;
                }
            }
            assertEquals(1, exitos, "exactamente una reserva debe ganar");
            assertEquals(1, conflictosHorario, "la otra debe recibir 409 de horario no disponible");
        } finally {
            ejecutor.shutdownNow();
        }

        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM cita WHERE barbero_id = ? AND estado IN ('PENDIENTE','CONFIRMADA','EN_ATENCION')",
                Integer.class, leo.getId()));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auditoria WHERE accion = 'cita.crear_publica'", Integer.class));
        assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM cliente", Integer.class));
    }

    @Test
    void concurrenciaMismoTelefonoEnDistintosBarberosDejaAUnaSolaActiva() throws Exception {
        ExecutorService ejecutor = Executors.newFixedThreadPool(2);
        try {
            // Tres rondas con teléfonos y horas distintas para ejercitar también la carrera de alta.
            String[] horas = {"2026-12-21T12:00", "2026-12-21T13:00", "2026-12-21T14:00"};
            for (int ronda = 0; ronda < horas.length; ronda++) {
                final int rondaActual = ronda;
                final String telefono = "90000020" + ronda;
                final String hora = horas[ronda];
                CountDownLatch listas = new CountDownLatch(2);
                CountDownLatch salida = new CountDownLatch(1);
                List<Future<Object>> futuros = new ArrayList<>();
                Long[] barberos = {leo.getId(), santi.getId()};
                for (int i = 0; i < 2; i++) {
                    final int n = i;
                    futuros.add(ejecutor.submit(() -> {
                        listas.countDown();
                        salida.await(5, TimeUnit.SECONDS);
                        try {
                            return (Object) reservaPublicaService.crearReservaPublica(
                                    "brooklyn",
                                    new CrearReservaPublicaRequest(
                                            fade.getId(),
                                            barberos[n],
                                            LocalDateTime.parse(hora),
                                            "Mismo Telefono",
                                            telefono,
                                            true),
                                    "ip-telefono-" + rondaActual + "-" + n);
                        } catch (Exception ex) {
                            return (Object) ex;
                        }
                    }));
                }
                assertTrue(listas.await(5, TimeUnit.SECONDS));
                salida.countDown();

                int exitos = 0;
                int limites = 0;
                for (Future<Object> futuro : futuros) {
                    Object resultado = futuro.get(20, TimeUnit.SECONDS);
                    if (resultado instanceof CitaPublicaCreadaResponse) {
                        exitos++;
                    } else {
                        ConflictoConCodigoException conflicto =
                                assertInstanceOf(ConflictoConCodigoException.class, resultado, () -> "resultado: " + resultado);
                        assertEquals("LIMITE_CITAS_ACTIVAS", conflicto.getCodigo());
                        limites++;
                    }
                }
                assertEquals(1, exitos, "ronda " + ronda + ": solo una reserva activa por teléfono");
                assertEquals(1, limites, "ronda " + ronda + ": la otra debe recibir 409 de límite");

                String telefonoE164 = "+51" + telefono;
                Long clienteId = jdbcTemplate.queryForObject(
                        "SELECT id FROM cliente WHERE telefono_e164 = ?", Long.class, telefonoE164);
                assertEquals(1, jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM cliente WHERE telefono_e164 = ?", Integer.class, telefonoE164));
                assertEquals(1, jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM cita WHERE cliente_id = ? AND estado IN ('PENDIENTE','CONFIRMADA')",
                        Integer.class, clienteId));
            }
        } finally {
            ejecutor.shutdownNow();
        }
        assertEquals(3, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auditoria WHERE accion = 'cita.crear_publica'", Integer.class));
    }
}
