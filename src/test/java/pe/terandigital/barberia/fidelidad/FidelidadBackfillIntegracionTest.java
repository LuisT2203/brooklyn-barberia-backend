package pe.terandigital.barberia.fidelidad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.model.EstadoCita;
import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;

import pe.terandigital.barberia.model.TarjetaFidelidad;
import pe.terandigital.barberia.service.FidelidadBackfillService;
/**
 * Backfill idempotente de fidelidad (configuración por defecto, tarjetas de clientes existentes
 * y SELLO_CITA históricos), alta de clientes con credenciales y restricciones de base de V6.
 */
class FidelidadBackfillIntegracionTest extends FidelidadBaseIntegracionTest {

    @Autowired
    private FidelidadBackfillService backfillService;

    @Test
    void migracionV6AplicadaYBackfillCompletaConfigTarjetasYSellosSinDuplicar() throws Exception {
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '6' AND success = 1", Integer.class));

        // Clientes históricos sin token/código (como los creados por V4/V5 antes de V6).
        Cliente maria = guardarCliente(negocio, "María García López", "987654321");
        Cliente bruno = guardarCliente(negocio, "Bruno Díaz", "987654322");
        assertNull(maria.getTarjetaToken());
        assertNull(bruno.getTarjetaCodigo());

        // Cita COMPLETADA histórica sin sello + cita CONFIRMADA que no debe sellarse.
        Cita completada = guardarCita(negocio, maria, leo, corte,
                LocalDateTime.of(2026, 12, 20, 10, 0), EstadoCita.COMPLETADA);
        completada.setCompletadoEn(utc("2026-12-20T10:30"));
        citaRepository.saveAndFlush(completada);
        guardarCita(negocio, bruno, leo, corte,
                LocalDateTime.of(2026, 12, 21, 16, 0), EstadoCita.CONFIRMADA);
        Cita enAtencion = guardarCita(negocio, bruno, dani, corte,
                LocalDateTime.of(2026, 12, 21, 17, 0), EstadoCita.EN_ATENCION);
        assertNotNull(enAtencion.getId());

        FidelidadBackfillService.Resultado primera = backfillService.ejecutarBackfill();
        assertEquals(2, primera.configuracionesCreadas(), "una configuración por negocio existente");
        assertEquals(2, primera.tarjetasCompletadas());
        assertEquals(1, primera.sellosHistoricosCreados());

        // Configuración por defecto para Brooklyn.
        TarjetaFidelidad config = tarjetaFidelidadRepository.findByNegocioId(negocio.getId()).orElseThrow();
        assertEquals("Tarjeta de fidelidad", config.getNombre());
        assertEquals(10, config.getSellosRequeridos());
        assertEquals("Corte gratis", config.getPremio());
        assertTrue(config.isActiva());
        assertNotNull(config.getCreadoEn());
        assertNotNull(config.getActualizadoEn());
        assertTrue(tarjetaFidelidadRepository.findByNegocioId(otroNegocio.getId()).isPresent());

        // Tarjetas de los clientes existentes: 43 chars base64url y 6 chars sin ambiguos.
        Cliente mariaBd = clienteRepository.findById(maria.getId()).orElseThrow();
        Cliente brunoBd = clienteRepository.findById(bruno.getId()).orElseThrow();
        assertTokenValido(mariaBd.getTarjetaToken());
        assertTokenValido(brunoBd.getTarjetaToken());
        assertCodigoValido(mariaBd.getTarjetaCodigo());
        assertCodigoValido(brunoBd.getTarjetaCodigo());
        assertFalse(mariaBd.getTarjetaToken().equals(brunoBd.getTarjetaToken()));
        assertFalse(mariaBd.getTarjetaCodigo().equals(brunoBd.getTarjetaCodigo()));
        assertFalse(mariaBd.getTarjetaToken().contains("987654321"));
        assertFalse(mariaBd.getTarjetaCodigo().contains(String.valueOf(mariaBd.getId())));

        // Un único SELLO_CITA por la cita COMPLETADA, del sistema (usuario_id NULL), con contexto.
        assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM evento_sello", Integer.class));
        assertEquals("SELLO_CITA", jdbcTemplate.queryForObject("SELECT tipo FROM evento_sello", String.class));
        assertEquals(1, jdbcTemplate.queryForObject("SELECT delta FROM evento_sello", Integer.class));
        assertEquals(completada.getId(), jdbcTemplate.queryForObject("SELECT cita_id FROM evento_sello", Long.class));
        assertEquals(maria.getId(), jdbcTemplate.queryForObject("SELECT cliente_id FROM evento_sello", Long.class));
        assertNull(jdbcTemplate.queryForObject("SELECT usuario_id FROM evento_sello", Long.class));
        assertNull(jdbcTemplate.queryForObject("SELECT motivo FROM evento_sello", String.class));
        assertEquals(corte.getId(), jdbcTemplate.queryForObject("SELECT servicio_id FROM evento_sello", Long.class));
        assertEquals(leo.getId(), jdbcTemplate.queryForObject("SELECT barbero_id FROM evento_sello", Long.class));
        assertEquals(LocalDateTime.of(2026, 12, 20, 15, 30),
                jdbcTemplate.queryForObject("SELECT creado_en FROM evento_sello", LocalDateTime.class));

        // Re-ejecutar es idempotente y no pisa una configuración ya editada.
        jdbcTemplate.update("UPDATE tarjeta_fidelidad SET nombre = 'Mi tarjeta' WHERE negocio_id = ?", negocio.getId());
        String tokenMaria = mariaBd.getTarjetaToken();
        String codigoMaria = mariaBd.getTarjetaCodigo();
        FidelidadBackfillService.Resultado segunda = backfillService.ejecutarBackfill();
        assertEquals(0, segunda.configuracionesCreadas());
        assertEquals(0, segunda.tarjetasCompletadas());
        assertEquals(0, segunda.sellosHistoricosCreados());
        assertEquals("Mi tarjeta", jdbcTemplate.queryForObject(
                "SELECT nombre FROM tarjeta_fidelidad WHERE negocio_id = ?", String.class, negocio.getId()));
        assertEquals(tokenMaria, jdbcTemplate.queryForObject(
                "SELECT tarjeta_token FROM cliente WHERE id = ?", String.class, maria.getId()));
        assertEquals(codigoMaria, jdbcTemplate.queryForObject(
                "SELECT tarjeta_codigo FROM cliente WHERE id = ?", String.class, maria.getId()));
        assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM evento_sello", Integer.class));

        // El historial del dueño muestra el evento de sistema sin actor (registradoPor null).
        MvcResult historial = getCon(sesionDueno(), "/api/admin/clientes/" + maria.getId() + "/sellos");
        assertEquals(200, estado(historial), cuerpo(historial));
        assertEquals(1, numero(historial, "$.sellosActuales"));
        assertEquals(1, numero(historial, "$.eventos.length()"));
        assertEquals("SELLO_CITA", texto(historial, "$.eventos[0].tipo"));
        assertEquals(completada.getId(), numero(historial, "$.eventos[0].citaId"));
        assertEquals("Corte clásico", texto(historial, "$.eventos[0].servicioNombre"));
        assertEquals("Leo", texto(historial, "$.eventos[0].barberoNombre"));
        assertEquals("2026-12-20T10:30", texto(historial, "$.eventos[0].fecha"));
        assertNull(ApiPruebaSoporte.jsonCrudo(historial, "$.eventos[0].registradoPor"));
    }

    @Test
    void altaAdminGeneraCredencialesYRegistraConsentimientoOpcional() throws Exception {
        var sesion = sesionDueno();

        MvcResult creado = postCon(sesion, "/api/admin/clientes",
                jsonCliente("  Rosa   Quispe ", "912 345 678", true));
        assertEquals(201, estado(creado), cuerpo(creado));
        long idRosa = numero(creado, "$.id");
        assertEquals("+51912345678", jdbcTemplate.queryForObject(
                "SELECT telefono_e164 FROM cliente WHERE id = ?", String.class, idRosa));
        assertEquals(LocalDateTime.of(2026, 12, 21, 15, 10), jdbcTemplate.queryForObject(
                "SELECT acepta_datos_en FROM cliente WHERE id = ?", LocalDateTime.class, idRosa));

        MvcResult detalle = getCon(sesion, "/api/admin/clientes/" + idRosa);
        assertEquals(200, estado(detalle), cuerpo(detalle));
        String token = texto(detalle, "$.tarjetaToken");
        String codigo = texto(detalle, "$.tarjetaCodigo");
        assertTokenValido(token);
        assertCodigoValido(codigo);
        assertEquals(0, numero(detalle, "$.sellosActuales"));
        assertEquals(10, numero(detalle, "$.sellosRequeridos"));
        assertEquals(false, booleano(detalle, "$.premioListo"));
        assertEquals(true, booleano(detalle, "$.programaActivo"));
        assertEquals("Tarjeta de fidelidad", texto(detalle, "$.tarjetaNombre"));
        assertEquals("Corte gratis", texto(detalle, "$.premio"));
        // Campos previos intactos.
        assertEquals("Rosa Quispe", texto(detalle, "$.nombre"));
        assertEquals("+51912345678", texto(detalle, "$.telefono"));
        assertNotNull(texto(detalle, "$.creadoEn"));

        // Sin aceptaDatos el alta sigue funcionando (compatibilidad) y sin consentimiento.
        MvcResult creado2 = postCon(sesion, "/api/admin/clientes",
                jsonCliente("Pedro Sin Consentimiento", "913333444", null));
        assertEquals(201, estado(creado2), cuerpo(creado2));
        long idPedro = numero(creado2, "$.id");
        assertNull(jdbcTemplate.queryForObject(
                "SELECT acepta_datos_en FROM cliente WHERE id = ?", LocalDateTime.class, idPedro));
        Cliente pedro = clienteRepository.findById(idPedro).orElseThrow();
        assertTokenValido(pedro.getTarjetaToken());
        assertCodigoValido(pedro.getTarjetaCodigo());
        assertFalse(token.equals(pedro.getTarjetaToken()));
        assertFalse(codigo.equals(pedro.getTarjetaCodigo()));

        // Búsqueda por código del staff encuentra al cliente recién creado.
        MvcResult busqueda = postCon(sesion, "/api/admin/tarjetas/buscar", jsonBuscar(" " + codigo.toLowerCase() + " ", null));
        assertEquals(200, estado(busqueda), cuerpo(busqueda));
        assertEquals(idRosa, numero(busqueda, "$.clienteId"));
    }

    @Test
    void restriccionesDeBaseDeFidelidadYEventos() {
        TarjetaFidelidad config = new TarjetaFidelidad(
                negocio, "Tarjeta", 10, "Premio", true, utc("2026-12-21T10:00"));
        tarjetaFidelidadRepository.saveAndFlush(config);

        // Una configuración por negocio y sellos requeridos entre 2 y 20.
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(
                "INSERT INTO tarjeta_fidelidad (negocio_id, nombre, sellos_requeridos, premio, activa, creado_en, actualizado_en) "
                        + "VALUES (?, 'Otra', 10, 'Premio', TRUE, NOW(6), NOW(6))",
                negocio.getId()));
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(
                "UPDATE tarjeta_fidelidad SET sellos_requeridos = 1 WHERE id = ?", config.getId()));
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(
                "UPDATE tarjeta_fidelidad SET sellos_requeridos = 21 WHERE id = ?", config.getId()));

        Cliente cliente = guardarCliente(negocio, "Cliente BD", "900111222");
        Cita cita = guardarCita(negocio, cliente, leo, corte,
                LocalDateTime.of(2026, 12, 21, 16, 0), EstadoCita.COMPLETADA);
        LocalDateTime ahora = LocalDateTime.now(ZoneOffset.UTC);
        String insertar = """
                INSERT INTO evento_sello (negocio_id, cliente_id, cita_id, tipo, delta, motivo, servicio_id,
                                          barbero_id, usuario_id, clave_idempotencia, creado_en)
                VALUES (?, ?, ?, ?, ?, ?, NULL, NULL, NULL, ?, ?)
                """;
        assertEquals(1, jdbcTemplate.update(insertar, negocio.getId(), cliente.getId(), cita.getId(),
                "SELLO_CITA", 1, null, null, ahora));

        // cita_id único: no se puede sellar dos veces la misma cita.
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(insertar,
                negocio.getId(), cliente.getId(), cita.getId(), "VISITA_LOCAL", 1, null, "otra-clave-1", ahora));
        // delta distinto de 0 y tipo válido.
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(insertar,
                negocio.getId(), cliente.getId(), null, "AJUSTE", 0, "Cero", "clave-delta-cero", ahora));
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(insertar,
                negocio.getId(), cliente.getId(), null, "OTRO", 1, null, "clave-tipo-malo", ahora));
        // clave de idempotencia única.
        assertEquals(1, jdbcTemplate.update(insertar, negocio.getId(), cliente.getId(), null,
                "VISITA_LOCAL", 1, null, "clave-repetida-1", ahora));
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(insertar,
                negocio.getId(), cliente.getId(), null, "VISITA_LOCAL", 1, null, "clave-repetida-1", ahora));
        // tarjeta_token y tarjeta_codigo únicos (token global, código por negocio).
        jdbcTemplate.update("UPDATE cliente SET tarjeta_token = ?, tarjeta_codigo = ? WHERE id = ?",
                "a".repeat(43), "ABC234", cliente.getId());
        Cliente otro = guardarCliente(negocio, "Otro Cliente", "900111333");
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(
                "UPDATE cliente SET tarjeta_token = ? WHERE id = ?", "a".repeat(43), otro.getId()));
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(
                "UPDATE cliente SET tarjeta_codigo = ? WHERE id = ?", "ABC234", otro.getId()));
        // El mismo código en otro negocio sí se permite.
        Cliente enOtro = guardarCliente(otroNegocio, "Cliente Otro", "900111444");
        jdbcTemplate.update("UPDATE cliente SET tarjeta_token = ?, tarjeta_codigo = ? WHERE id = ?",
                "b".repeat(43), "ABC234", enOtro.getId());
        assertEquals("ABC234", jdbcTemplate.queryForObject(
                "SELECT tarjeta_codigo FROM cliente WHERE id = ?", String.class, enOtro.getId()));
    }
}
