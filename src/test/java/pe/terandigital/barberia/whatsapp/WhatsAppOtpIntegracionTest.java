package pe.terandigital.barberia.whatsapp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.model.EstadoCita;
import pe.terandigital.barberia.model.OrigenCita;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte.SesionPrueba;
import pe.terandigital.barberia.soporte.RelojMutableConfig;
import pe.terandigital.barberia.service.whatsapp.EnvioPlantillaWhatsApp;

/**
 * Integración de la verificación de teléfono por WhatsApp (proveedor falso, sin red): OTP en
 * reserva pública, bloqueo de confirmación, verificación/reenvío, intentos, expiración,
 * cooldown, límites, fallo del proveedor sin romper la reserva y campos nuevos en los DTO.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(RelojMutableConfig.class)
class WhatsAppOtpIntegracionTest extends WhatsAppBaseIntegracionTest {

    @Test
    void reservaConTelefonoNuevoEnviaOtpHasheadoYRequiereVerificacion() throws Exception {
        MvcResult reserva = reservarSimple("987654321");
        assertEquals(201, reserva.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(reserva));
        assertEquals(true, ApiPruebaSoporte.jsonCrudo(reserva, "$.requiereVerificacionTelefono"));
        assertNotNull(ApiPruebaSoporte.json(reserva, "$.tarjetaToken"));
        String token = ApiPruebaSoporte.json(reserva, "$.gestionToken");
        assertTrue(token.matches("^[A-Za-z0-9_-]{43}$"));

        String cuerpo = ApiPruebaSoporte.cuerpo(reserva);
        assertFalse(cuerpo.contains("987654321"), "la respuesta no expone el teléfono");

        assertEquals(1, fake.totalEnvios());
        EnvioPlantillaWhatsApp envio = fake.ultimoEnvio();
        assertEquals("+51987654321", envio.telefonoE164());
        assertEquals("verificacion_telefono", envio.plantilla());
        // Copy code (Authentication): el mismo código va en el body y en el botón.
        assertEquals(1, envio.parametrosCuerpo().size());
        String codigo = envio.parametrosCuerpo().get(0);
        assertTrue(codigo.matches("^\\d{6}$"), "código OTP de 6 dígitos");
        assertEquals(codigo, envio.parametroBotonUrl(),
                "el botón Copy code del OTP debe recibir el mismo código que el body");
        assertTrue(envio.directo(), "el OTP usa el envío síncrono sendDirectly");
        assertNotNull(envio.externalId());
        assertTrue(envio.externalId().startsWith("otp-"));
        assertFalse(cuerpo.contains(codigo), "la respuesta no expone el código");

        Long citaId = idUltimaCita();
        Long clienteId = clienteIdDeCita(citaId);
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM codigo_whatsapp", Integer.class));
        Map<String, Object> fila = jdbcTemplate.queryForMap(
                "SELECT id, proposito, telefono_e164, codigo_hash, intentos, max_intentos, consumido_en "
                        + "FROM codigo_whatsapp WHERE cliente_id = ?",
                clienteId);
        Long codigoId = ((Number) fila.get("id")).longValue();
        String hash = (String) fila.get("codigo_hash");
        assertEquals("VERIFICAR_TELEFONO", fila.get("proposito"));
        assertEquals("+51987654321", fila.get("telefono_e164"));
        assertTrue(hash.matches("^[0-9a-f]{64}$"), "HMAC-SHA256 hex");
        assertNotEquals(codigo, hash);
        assertFalse(hash.contains(codigo), "no guarda el código en claro");
        assertEquals(0, ((Number) fila.get("intentos")).intValue());
        assertEquals(5, ((Number) fila.get("max_intentos")).intValue());
        assertNull(fila.get("consumido_en"));
        assertEquals(LocalDateTime.of(2026, 12, 21, 15, 10, 0), jdbcTemplate.queryForObject(
                "SELECT creado_en FROM codigo_whatsapp WHERE id = ?", LocalDateTime.class, codigoId));
        assertEquals(LocalDateTime.of(2026, 12, 21, 15, 20, 0), jdbcTemplate.queryForObject(
                "SELECT expira_en FROM codigo_whatsapp WHERE id = ?", LocalDateTime.class, codigoId));
        assertEquals(LocalDateTime.of(2026, 12, 21, 15, 10, 0), jdbcTemplate.queryForObject(
                "SELECT ultimo_envio_en FROM codigo_whatsapp WHERE id = ?", LocalDateTime.class, codigoId));

        assertEquals("telefono.codigo_enviado", jdbcTemplate.queryForObject(
                "SELECT accion FROM auditoria WHERE accion = 'telefono.codigo_enviado'", String.class));
        assertEquals("cliente", jdbcTemplate.queryForObject(
                "SELECT entidad FROM auditoria WHERE accion = 'telefono.codigo_enviado'", String.class));
        assertEquals(clienteId, jdbcTemplate.queryForObject(
                "SELECT entidad_id FROM auditoria WHERE accion = 'telefono.codigo_enviado'", Long.class));
        assertNull(jdbcTemplate.queryForObject(
                "SELECT usuario_id FROM auditoria WHERE accion = 'telefono.codigo_enviado'", Long.class));
        assertAuditoriaSinSecretos(codigo, hash);
    }

    @Test
    void telefonoYaVerificadoReservaSinOtpYNoRequiereVerificacion() throws Exception {
        Cliente existente = guardarCliente(negocio, "Ana Verificada", "987654321");
        existente.marcarTelefonoVerificado(Instant.parse("2026-12-20T15:00:00Z"));
        clienteRepository.saveAndFlush(existente);

        MvcResult reserva = reservarSimple("987654321");
        assertEquals(201, reserva.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(reserva));
        assertEquals(false, ApiPruebaSoporte.jsonCrudo(reserva, "$.requiereVerificacionTelefono"));
        String token = ApiPruebaSoporte.json(reserva, "$.gestionToken");
        assertEquals(0, fake.totalEnvios());
        assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM codigo_whatsapp", Integer.class));

        mockMvc.perform(get("/api/publico/citas/" + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("PENDIENTE"))
                .andExpect(jsonPath("$.telefonoVerificado").value(true))
                .andExpect(jsonPath("$.requiereVerificacionTelefono").value(false));

        Long citaId = idUltimaCita();
        SesionPrueba sesionDueno = sesionDuenoBrooklyn();
        SesionPrueba sesionLeo = sesionLeoBarbero();
        MvcResult confirmada = confirmarDueno(citaId, sesionDueno);
        assertEquals(200, confirmada.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(confirmada));
        assertEquals("CONFIRMADA", ApiPruebaSoporte.json(confirmada, "$.estado"));
        assertEquals(true, ApiPruebaSoporte.jsonCrudo(confirmada, "$.telefonoVerificado"));
        assertEquals("CONFIRMADA", estadoCitaBd(citaId));

        mockMvc.perform(get("/api/admin/agenda").session(sesionDueno.sesion()).param("fecha", "2026-12-21"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.citas[0].telefonoVerificado").value(true))
                .andExpect(jsonPath("$.citas[0].cliente.telefono").value("+51987654321"));
        mockMvc.perform(get("/api/barbero/agenda").session(sesionLeo.sesion()).param("fecha", "2026-12-21"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.citas[0].telefonoVerificado").value(true))
                .andExpect(jsonPath("$.citas[0].cliente.telefono").doesNotExist());
    }

    @Test
    void bloqueaConfirmacionDeReservaPublicaSinVerificarHastaIngresarElCodigo() throws Exception {
        MvcResult reserva = reservarSimple("987654321");
        assertEquals(201, reserva.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(reserva));
        String token = ApiPruebaSoporte.json(reserva, "$.gestionToken");
        Long citaId = idUltimaCita();
        Long clienteId = clienteIdDeCita(citaId);
        String codigo = codigoActivoDeUltimaCita();
        String incorrecto = codigoIncorrecto(codigo);
        String hash = jdbcTemplate.queryForObject(
                "SELECT codigo_hash FROM codigo_whatsapp WHERE cliente_id = ?", String.class, clienteId);

        SesionPrueba sesionDueno = sesionDuenoBrooklyn();
        SesionPrueba sesionLeo = sesionLeoBarbero();

        mockMvc.perform(get("/api/admin/agenda").session(sesionDueno.sesion()).param("fecha", "2026-12-21"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.citas[0].id").value(citaId))
                .andExpect(jsonPath("$.citas[0].estado").value("PENDIENTE"))
                .andExpect(jsonPath("$.citas[0].origen").value("PUBLICA"))
                .andExpect(jsonPath("$.citas[0].telefonoVerificado").value(false))
                .andExpect(jsonPath("$.citas[0].cliente.telefono").value("+51987654321"));
        mockMvc.perform(get("/api/barbero/agenda").session(sesionLeo.sesion()).param("fecha", "2026-12-21"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.citas[0].telefonoVerificado").value(false))
                .andExpect(jsonPath("$.citas[0].cliente.telefono").doesNotExist());
        mockMvc.perform(get("/api/publico/citas/" + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("PENDIENTE"))
                .andExpect(jsonPath("$.telefonoVerificado").value(false))
                .andExpect(jsonPath("$.requiereVerificacionTelefono").value(true));

        // Dueño y barbero reciben el mismo conflicto con código claro.
        esperarError(confirmarDueno(citaId, sesionDueno), 409, "TELEFONO_NO_VERIFICADO", "verificar");
        esperarError(confirmarBarbero(citaId, sesionLeo), 409, "TELEFONO_NO_VERIFICADO", "verificar");
        assertEquals("PENDIENTE", estadoCitaBd(citaId));
        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auditoria WHERE accion = 'cita.confirmar'", Integer.class));

        // Código incorrecto: 400 genérico, sin revelar datos, con intento contabilizado.
        MvcResult malo = verificar(token, incorrecto);
        esperarCodigoInvalido(malo);
        assertEquals("PENDIENTE", estadoCitaBd(citaId));
        assertNull(jdbcTemplate.queryForObject(
                "SELECT telefono_verificado_en FROM cliente WHERE id = ?", LocalDateTime.class, clienteId));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT intentos FROM codigo_whatsapp WHERE cliente_id = ?", Integer.class, clienteId));
        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auditoria WHERE accion = 'telefono.verificado'", Integer.class));

        // Código correcto: verifica el teléfono y devuelve el estado de la cita.
        MvcResult verificado = verificar(token, codigo);
        assertEquals(200, verificado.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(verificado));
        assertEquals("PENDIENTE", ApiPruebaSoporte.json(verificado, "$.estado"));
        assertEquals(true, ApiPruebaSoporte.jsonCrudo(verificado, "$.telefonoVerificado"));
        assertEquals(false, ApiPruebaSoporte.jsonCrudo(verificado, "$.requiereVerificacionTelefono"));
        assertEquals(LocalDateTime.of(2026, 12, 21, 15, 10, 0), jdbcTemplate.queryForObject(
                "SELECT telefono_verificado_en FROM cliente WHERE id = ?", LocalDateTime.class, clienteId));
        assertEquals(LocalDateTime.of(2026, 12, 21, 15, 10, 0), jdbcTemplate.queryForObject(
                "SELECT consumido_en FROM codigo_whatsapp WHERE cliente_id = ?", LocalDateTime.class, clienteId));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT intentos FROM codigo_whatsapp WHERE cliente_id = ?", Integer.class, clienteId));
        assertEquals("cliente", jdbcTemplate.queryForObject(
                "SELECT entidad FROM auditoria WHERE accion = 'telefono.verificado'", String.class));
        assertEquals(clienteId, jdbcTemplate.queryForObject(
                "SELECT entidad_id FROM auditoria WHERE accion = 'telefono.verificado'", Long.class));
        assertNull(jdbcTemplate.queryForObject(
                "SELECT usuario_id FROM auditoria WHERE accion = 'telefono.verificado'", Long.class));
        String datosVerificado = jdbcTemplate.queryForObject(
                "SELECT datos_json FROM auditoria WHERE accion = 'telefono.verificado'", String.class);
        assertTrue(datosVerificado.contains("VERIFICAR_TELEFONO"));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auditoria WHERE accion = 'telefono.verificado'", Integer.class));
        assertAuditoriaSinSecretos(codigo, hash);

        mockMvc.perform(get("/api/publico/citas/" + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("PENDIENTE"))
                .andExpect(jsonPath("$.telefonoVerificado").value(true))
                .andExpect(jsonPath("$.requiereVerificacionTelefono").value(false));

        // Un código ya consumido vuelve a dar el error genérico.
        esperarCodigoInvalido(verificar(token, codigo));

        // Ya verificado, el dueño confirma y la UI/agenda ve telefonoVerificado=true.
        MvcResult confirmada = confirmarDueno(citaId, sesionDueno);
        assertEquals(200, confirmada.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(confirmada));
        assertEquals("CONFIRMADA", ApiPruebaSoporte.json(confirmada, "$.estado"));
        assertEquals(true, ApiPruebaSoporte.jsonCrudo(confirmada, "$.telefonoVerificado"));
        assertEquals("CONFIRMADA", estadoCitaBd(citaId));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auditoria WHERE accion = 'cita.confirmar' AND usuario_id IS NOT NULL",
                Integer.class));
        mockMvc.perform(get("/api/publico/citas/" + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("CONFIRMADA"))
                .andExpect(jsonPath("$.telefonoVerificado").value(true))
                .andExpect(jsonPath("$.requiereVerificacionTelefono").value(false));
        mockMvc.perform(get("/api/admin/agenda").session(sesionDueno.sesion()).param("fecha", "2026-12-21"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.citas[0].estado").value("CONFIRMADA"))
                .andExpect(jsonPath("$.citas[0].telefonoVerificado").value(true));

        // Cita manual ADMIN PENDIENTE: confirma sin OTP aunque el teléfono no esté verificado.
        Cliente clienteManual = guardarCliente(negocio, "Manual Sin Verificar", "900000001");
        Cita manual = guardarCita(negocio, clienteManual, leo, corte,
                java.time.LocalDateTime.parse("2026-12-21T17:00"), EstadoCita.PENDIENTE);
        assertEquals(OrigenCita.ADMIN, manual.getOrigen());
        MvcResult confirmadaManual = confirmarDueno(manual.getId(), sesionDueno);
        assertEquals(200, confirmadaManual.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(confirmadaManual));
        assertEquals("CONFIRMADA", ApiPruebaSoporte.json(confirmadaManual, "$.estado"));
        assertEquals(false, ApiPruebaSoporte.jsonCrudo(confirmadaManual, "$.telefonoVerificado"));
        assertNull(jdbcTemplate.queryForObject(
                "SELECT telefono_verificado_en FROM cliente WHERE id = ?", LocalDateTime.class, clienteManual.getId()));
        assertEquals(1, fake.totalEnvios(), "la cita manual no genera código OTP");
    }

    @Test
    void verificarRechazaFormatoInvalidoConMensajeGenericoSinGastarIntentos() throws Exception {
        String token = reservarYToken("900000002");
        Long clienteId = clienteIdDeCita(idUltimaCita());
        String codigo = codigoActivoDeUltimaCita();

        esperarCodigoInvalido(verificar(token, ""));
        esperarCodigoInvalido(verificar(token, "12345"));
        esperarCodigoInvalido(verificar(token, "abcdef"));
        esperarCodigoInvalido(verificar(token, null));

        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT intentos FROM codigo_whatsapp WHERE cliente_id = ?", Integer.class, clienteId));
        assertNull(jdbcTemplate.queryForObject(
                "SELECT consumido_en FROM codigo_whatsapp WHERE cliente_id = ?", LocalDateTime.class, clienteId));

        MvcResult ok = verificar(token, codigo);
        assertEquals(200, ok.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(ok));
        assertEquals(true, ApiPruebaSoporte.jsonCrudo(ok, "$.telefonoVerificado"));
    }

    @Test
    void tokenInvalidoDevuelve404GenericoEnVerificarYReenviar() throws Exception {
        esperarError(verificar("no-existe", "123456"), 404, null, "Enlace no válido");
        esperarError(reenviar("no-existe"), 404, null, "Enlace no válido");
        assertEquals(0, fake.totalEnvios());
    }

    @Test
    void cincoIntentosFallidosInvalidanElCodigoYElReenvioPermiteContinuar() throws Exception {
        String token = reservarYToken("900000003");
        Long citaId = idUltimaCita();
        Long clienteId = clienteIdDeCita(citaId);
        String correcto = codigoActivoDeUltimaCita();
        String incorrecto = codigoIncorrecto(correcto);
        Long codigoOriginalId = jdbcTemplate.queryForObject(
                "SELECT id FROM codigo_whatsapp WHERE cliente_id = ?", Long.class, clienteId);

        for (int intento = 1; intento <= 5; intento++) {
            esperarCodigoInvalido(verificar(token, incorrecto));
            assertEquals(intento, jdbcTemplate.queryForObject(
                    "SELECT intentos FROM codigo_whatsapp WHERE id = ?", Integer.class, codigoOriginalId));
        }
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT consumido_en FROM codigo_whatsapp WHERE id = ?", LocalDateTime.class, codigoOriginalId));
        assertNull(jdbcTemplate.queryForObject(
                "SELECT telefono_verificado_en FROM cliente WHERE id = ?", LocalDateTime.class, clienteId));

        // Con el código agotado/invalidado el código correcto ya no sirve.
        esperarCodigoInvalido(verificar(token, correcto));
        assertNull(jdbcTemplate.queryForObject(
                "SELECT telefono_verificado_en FROM cliente WHERE id = ?", LocalDateTime.class, clienteId));
        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auditoria WHERE accion = 'telefono.verificado'", Integer.class));

        // Pasado el cooldown, el reenvío invalida el anterior y crea uno nuevo.
        reloj.avanzar(Duration.ofSeconds(60));
        MvcResult reenvio = reenviar(token);
        assertEquals(200, reenvio.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(reenvio));
        assertEquals(2, fake.totalEnvios());
        String nuevo = codigoActivoDeUltimaCita();
        assertTrue(nuevo.matches("^\\d{6}$"));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM codigo_whatsapp WHERE cliente_id = ? AND consumido_en IS NULL",
                Integer.class, clienteId));
        Long nuevoId = jdbcTemplate.queryForObject(
                "SELECT id FROM codigo_whatsapp WHERE cliente_id = ? AND consumido_en IS NULL",
                Long.class, clienteId);
        assertNotEquals(codigoOriginalId, nuevoId);

        MvcResult verificado = verificar(token, nuevo);
        assertEquals(200, verificado.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(verificado));
        assertEquals(true, ApiPruebaSoporte.jsonCrudo(verificado, "$.telefonoVerificado"));
        assertEquals(LocalDateTime.of(2026, 12, 21, 15, 11, 0), jdbcTemplate.queryForObject(
                "SELECT telefono_verificado_en FROM cliente WHERE id = ?", LocalDateTime.class, clienteId));
    }

    @Test
    void codigoVencidoNoSirveYTrasElVencimientoElReenvioGeneraUnoNuevo() throws Exception {
        String token = reservarYToken("900000004");
        Long clienteId = clienteIdDeCita(idUltimaCita());
        String vencido = codigoActivoDeUltimaCita();

        reloj.avanzar(Duration.ofMinutes(10)); // 10:20 Lima = 15:20 UTC, límite inclusive
        esperarCodigoInvalido(verificar(token, vencido));
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT consumido_en FROM codigo_whatsapp WHERE cliente_id = ?", LocalDateTime.class, clienteId));
        assertNull(jdbcTemplate.queryForObject(
                "SELECT telefono_verificado_en FROM cliente WHERE id = ?", LocalDateTime.class, clienteId));

        MvcResult reenvio = reenviar(token);
        assertEquals(200, reenvio.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(reenvio));
        assertEquals(2, fake.totalEnvios());
        String nuevo = codigoActivoDeUltimaCita();
        MvcResult verificado = verificar(token, nuevo);
        assertEquals(200, verificado.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(verificado));
        assertEquals(true, ApiPruebaSoporte.jsonCrudo(verificado, "$.telefonoVerificado"));
        assertEquals(LocalDateTime.of(2026, 12, 21, 15, 20, 0), jdbcTemplate.queryForObject(
                "SELECT telefono_verificado_en FROM cliente WHERE id = ?", LocalDateTime.class, clienteId));
    }

    @Test
    void reenvioRespetaCooldownDeSesentaSegundosYMaximoTresEmisionesPorHora() throws Exception {
        String token = reservarYToken("900000005");
        Long clienteId = clienteIdDeCita(idUltimaCita());
        String primero = codigoActivoDeUltimaCita();

        // Reenvío inmediato: 429 con Retry-After ~60 s y sin crear otro código.
        MvcResult inmediato = reenviar(token);
        esperarError(inmediato, 429, "DEMASIADAS_SOLICITUDES", "Espera");
        assertEquals(60, segundosRetryAfter(inmediato));
        assertEquals(1, fake.totalEnvios());
        assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM codigo_whatsapp", Integer.class));

        // A los 59 s todavía falta 1 s.
        reloj.avanzar(Duration.ofSeconds(59));
        MvcResult casi = reenviar(token);
        esperarError(casi, 429, "DEMASIADAS_SOLICITUDES", "Espera");
        assertEquals(1, segundosRetryAfter(casi));
        assertEquals(1, fake.totalEnvios());

        // A los 60 s se permite: invalida el anterior y emite el segundo.
        reloj.avanzar(Duration.ofSeconds(1));
        MvcResult segundoReenvio = reenviar(token);
        assertEquals(200, segundoReenvio.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(segundoReenvio));
        assertEquals(2, fake.totalEnvios());
        assertEquals(2, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM codigo_whatsapp", Integer.class));
        String segundo = codigoActivoDeUltimaCita();
        assertTrue(segundo.matches("^\\d{6}$"));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM codigo_whatsapp WHERE cliente_id = ? AND consumido_en IS NULL",
                Integer.class, clienteId));

        // Reenvío inmediato tras el segundo envío: cooldown otra vez.
        esperarError(reenviar(token), 429, "DEMASIADAS_SOLICITUDES", "Espera");

        // A los 60 s del segundo envío se permite el tercero (tercera emisión de la hora).
        reloj.avanzar(Duration.ofSeconds(60));
        MvcResult tercerReenvio = reenviar(token);
        assertEquals(200, tercerReenvio.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(tercerReenvio));
        assertEquals(3, fake.totalEnvios());
        assertEquals(3, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM codigo_whatsapp", Integer.class));

        // Cuarta emisión dentro de la misma hora: 429 hasta que venza la ventana de 1 hora.
        reloj.avanzar(Duration.ofSeconds(60));
        MvcResult cuarto = reenviar(token);
        esperarError(cuarto, 429, "DEMASIADAS_SOLICITUDES", "varios códigos");
        long espera = segundosRetryAfter(cuarto);
        assertTrue(espera > 3000 && espera <= 3600, "Retry-After hasta vencer la hora: " + espera);
        assertEquals(3, fake.totalEnvios());
        assertEquals(3, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM codigo_whatsapp", Integer.class));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM codigo_whatsapp WHERE cliente_id = ? AND consumido_en IS NULL",
                Integer.class, clienteId));
        List<Map<String, Object>> filas = jdbcTemplate.queryForList(
                "SELECT consumido_en FROM codigo_whatsapp ORDER BY id");
        assertEquals(2, filas.stream().filter(f -> f.get("consumido_en") != null).count());
        assertTrue(primero.matches("^\\d{6}$"));
    }

    @Test
    void reenvioIdempotenteSiYaVerificoYConflictoClaroSiLaCitaNoEstaPendiente() throws Exception {
        String token = reservarYToken("900000006");
        Long citaId = idUltimaCita();
        String codigo = codigoActivoDeUltimaCita();
        assertEquals(200, verificar(token, codigo).getResponse().getStatus());
        int enviosAntes = fake.totalEnvios();

        // Teléfono verificado y cita PENDIENTE: 200 idempotente sin nuevo código ni envío.
        MvcResult idempotente = reenviar(token);
        assertEquals(200, idempotente.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(idempotente));
        assertEquals(true, ApiPruebaSoporte.jsonCrudo(idempotente, "$.telefonoVerificado"));
        assertEquals(false, ApiPruebaSoporte.jsonCrudo(idempotente, "$.requiereVerificacionTelefono"));
        assertEquals("PENDIENTE", ApiPruebaSoporte.json(idempotente, "$.estado"));
        assertEquals(enviosAntes, fake.totalEnvios());
        assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM codigo_whatsapp", Integer.class));

        // Estados no PENDIENTE: error claro de estado y sin envíos.
        for (String estado : new String[] {"EXPIRADA", "CANCELADA", "CONFIRMADA", "NO_ASISTIO", "COMPLETADA"}) {
            jdbcTemplate.update("UPDATE cita SET estado = ? WHERE id = ?", estado, citaId);
            MvcResult conflicto = reenviar(token);
            esperarError(conflicto, 409, "ESTADO_NO_PERMITIDO", estado);
            assertEquals(enviosAntes, fake.totalEnvios());
        }
    }

    @Test
    void falloDelProveedorNoRompeLaReservaYElReenvioInmediatoFunciona() throws Exception {
        fake.fallarProximo();
        MvcResult reserva = reservarSimple("987654321");
        assertEquals(201, reserva.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(reserva));
        assertEquals(true, ApiPruebaSoporte.jsonCrudo(reserva, "$.requiereVerificacionTelefono"));
        String token = ApiPruebaSoporte.json(reserva, "$.gestionToken");
        Long citaId = idUltimaCita();
        Long clienteId = clienteIdDeCita(citaId);

        assertEquals("PENDIENTE", estadoCitaBd(citaId));
        assertEquals(0, fake.totalEnvios());
        assertEquals(1, fake.totalFallos());
        assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM codigo_whatsapp", Integer.class));
        assertEquals(LocalDateTime.of(2026, 12, 21, 15, 10, 0), jdbcTemplate.queryForObject(
                "SELECT creado_en FROM codigo_whatsapp WHERE cliente_id = ?", LocalDateTime.class, clienteId));
        assertNull(jdbcTemplate.queryForObject(
                "SELECT ultimo_envio_en FROM codigo_whatsapp WHERE cliente_id = ?", LocalDateTime.class, clienteId));

        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auditoria WHERE accion = 'telefono.codigo_enviado'", Integer.class));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auditoria WHERE accion = 'telefono.codigo_fallido'", Integer.class));
        String datosFallido = jdbcTemplate.queryForObject(
                "SELECT datos_json FROM auditoria WHERE accion = 'telefono.codigo_fallido'", String.class);
        assertTrue(datosFallido.contains("SIMULADO"));
        String hashFallido = jdbcTemplate.queryForObject(
                "SELECT codigo_hash FROM codigo_whatsapp WHERE cliente_id = ?", String.class, clienteId);
        assertFalse(datosFallido.contains(hashFallido));
        assertFalse(datosFallido.contains("987654321"));
        assertFalse(datosFallido.contains("+51987654321"));
        assertEquals("cliente", jdbcTemplate.queryForObject(
                "SELECT entidad FROM auditoria WHERE accion = 'telefono.codigo_fallido'", String.class));
        assertEquals(clienteId, jdbcTemplate.queryForObject(
                "SELECT entidad_id FROM auditoria WHERE accion = 'telefono.codigo_fallido'", Long.class));

        // Sin envío exitoso previo no hay cooldown: el reenvío inmediato funciona.
        MvcResult reenvio = reenviar(token);
        assertEquals(200, reenvio.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(reenvio));
        assertEquals(1, fake.totalEnvios());
        assertEquals(1, fake.totalFallos());
        String nuevo = codigoActivoDeUltimaCita();
        assertTrue(nuevo.matches("^\\d{6}$"));
        assertEquals(2, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM codigo_whatsapp", Integer.class));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM codigo_whatsapp WHERE cliente_id = ? AND consumido_en IS NULL",
                Integer.class, clienteId));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auditoria WHERE accion = 'telefono.codigo_enviado'", Integer.class));
        String hashNuevo = jdbcTemplate.queryForObject(
                "SELECT codigo_hash FROM codigo_whatsapp WHERE cliente_id = ? AND consumido_en IS NULL",
                String.class, clienteId);
        assertAuditoriaSinSecretos(nuevo, hashNuevo);

        MvcResult verificado = verificar(token, nuevo);
        assertEquals(200, verificado.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(verificado));
        assertEquals(true, ApiPruebaSoporte.jsonCrudo(verificado, "$.telefonoVerificado"));
    }

    @Test
    void clienteEnOptOutNoRecibeOtpSeLePermiteConfirmarYReenviarDa409() throws Exception {
        String[] telefonos = {"900000050", "900000051"};
        String[] inicios = {"2026-12-21T16:00", "2026-12-21T16:30"};
        for (int i = 0; i < 2; i++) {
            Cliente cliente = guardarCliente(negocio, "OptOut " + i, telefonos[i]);
            cliente.marcarOptOutMensajes(Instant.parse("2026-12-20T15:00:00Z"));
            clienteRepository.saveAndFlush(cliente);

            MvcResult reserva = reservarSimple(telefonos[i], "OptOut " + i, inicios[i]);
            assertEquals(201, reserva.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(reserva));
            assertEquals(false, ApiPruebaSoporte.jsonCrudo(reserva, "$.requiereVerificacionTelefono"));
            String token = ApiPruebaSoporte.json(reserva, "$.gestionToken");
            long citaId = idUltimaCita();

            MvcResult detalle = detalle(token);
            assertEquals(200, detalle.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(detalle));
            assertEquals(false, ApiPruebaSoporte.jsonCrudo(detalle, "$.requiereVerificacionTelefono"));
            assertEquals(false, ApiPruebaSoporte.jsonCrudo(detalle, "$.telefonoVerificado"));
            esperarError(reenviar(token), 409, "MENSAJES_WHATSAPP_DESACTIVADOS",
                    "Este número no recibe mensajes de WhatsApp");
            assertEquals(0, jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM codigo_whatsapp WHERE cliente_id = ?", Integer.class, cliente.getId()));

            MvcResult confirmada = i == 0
                    ? confirmarDueno(citaId, sesionDuenoBrooklyn())
                    : confirmarBarbero(citaId, sesionLeoBarbero());
            assertEquals(200, confirmada.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(confirmada));
            assertEquals("CONFIRMADA", ApiPruebaSoporte.json(confirmada, "$.estado"));
        }
        assertEquals(0, fake.totalEnvios());
        assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM codigo_whatsapp", Integer.class));
        assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM notificacion", Integer.class));
    }
}
