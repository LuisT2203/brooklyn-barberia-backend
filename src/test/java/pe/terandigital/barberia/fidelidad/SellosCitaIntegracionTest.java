package pe.terandigital.barberia.fidelidad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.model.EstadoCita;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;

import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.service.FidelidadBackfillService;
/**
 * Finalizar una cita crea SELLO_CITA (+1) con el actor que finaliza (dueño o barbero de su
 * cita), en la misma transacción, idempotente y sin sumar si el programa está inactivo. El
 * historial del dueño muestra el actor y el backfill histórico queda como sistema (null).
 */
class SellosCitaIntegracionTest extends FidelidadBaseIntegracionTest {

    @Autowired
    private FidelidadBackfillService backfillService;

    private long crearCitaManual(MvcResult sesionResultado, ClienteCreado cliente, String inicio) throws Exception {
        var sesion = sesionDueno();
        MvcResult cita = postCon(sesion, "/api/admin/citas", """
                {"servicioId":%d,"barberoId":%d,"clienteId":%d,"inicio":"%s"}
                """.formatted(corte.getId(), leo.getId(), cliente.id(), inicio));
        assertEquals(201, estado(cita), cuerpo(cita));
        return numero(cita, "$.id");
    }

    @Test
    void finalizarComoDuenoGeneraSelloConActorDuenoAuidtoriaEHistorial() throws Exception {
        var sesion = sesionDueno();
        ClienteCreado cliente = crearCliente(sesion, "María García López", "987000001");
        long citaId = crearCitaManual(null, cliente, "2026-12-21T11:00");

        assertEquals(200, estado(postCon(sesion, "/api/admin/citas/" + citaId + "/atender", null)));
        MvcResult finalizada = postCon(sesion, "/api/admin/citas/" + citaId + "/finalizar", null);
        assertEquals(200, estado(finalizada), cuerpo(finalizada));
        assertEquals("COMPLETADA", texto(finalizada, "$.estado"));
        assertEquals("2026-12-21T10:10", texto(finalizada, "$.completadoEn"));

        // Un único evento SELLO_CITA con actor dueño y contexto de la cita.
        assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM evento_sello", Integer.class));
        assertEquals("SELLO_CITA", jdbcTemplate.queryForObject("SELECT tipo FROM evento_sello", String.class));
        assertEquals(1, jdbcTemplate.queryForObject("SELECT delta FROM evento_sello", Integer.class));
        assertEquals(citaId, jdbcTemplate.queryForObject("SELECT cita_id FROM evento_sello", Long.class));
        assertEquals(cliente.id(), jdbcTemplate.queryForObject("SELECT cliente_id FROM evento_sello", Long.class));
        assertEquals(admin.getId(), jdbcTemplate.queryForObject("SELECT usuario_id FROM evento_sello", Long.class));
        assertEquals(corte.getId(), jdbcTemplate.queryForObject("SELECT servicio_id FROM evento_sello", Long.class));
        assertEquals(leo.getId(), jdbcTemplate.queryForObject("SELECT barbero_id FROM evento_sello", Long.class));
        assertNull(jdbcTemplate.queryForObject("SELECT motivo FROM evento_sello", String.class));
        assertNull(jdbcTemplate.queryForObject("SELECT clave_idempotencia FROM evento_sello", String.class));
        assertEquals(LocalDateTime.of(2026, 12, 21, 15, 10),
                jdbcTemplate.queryForObject("SELECT creado_en FROM evento_sello", LocalDateTime.class));
        Long eventoId = jdbcTemplate.queryForObject("SELECT id FROM evento_sello", Long.class);

        // Auditoría del sello en la misma transacción, con actor dueño.
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auditoria WHERE accion = 'sello.otorgar_cita' AND entidad = 'evento_sello' AND entidad_id = ?",
                Integer.class, eventoId));
        assertEquals(admin.getId(), jdbcTemplate.queryForObject(
                "SELECT usuario_id FROM auditoria WHERE accion = 'sello.otorgar_cita' AND entidad_id = ?",
                Long.class, eventoId));
        String datosAuditoria = jdbcTemplate.queryForObject(
                "SELECT datos_json FROM auditoria WHERE accion = 'sello.otorgar_cita' AND entidad_id = ?",
                String.class, eventoId).replaceAll("\\s+", "");
        assertTrue(datosAuditoria.contains("\"citaId\":" + citaId), datosAuditoria);
        assertTrue(datosAuditoria.contains("\"delta\":1"), datosAuditoria);
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auditoria WHERE accion = 'cita.finalizar' AND entidad = 'cita' AND entidad_id = ?",
                Integer.class, citaId));

        // Ficha del cliente ampliada con resumen de tarjeta sin romper campos previos.
        MvcResult detalle = getCon(sesion, "/api/admin/clientes/" + cliente.id());
        assertEquals(200, estado(detalle), cuerpo(detalle));
        assertEquals("María García López", texto(detalle, "$.nombre"));
        assertEquals("+51987000001", texto(detalle, "$.telefono"));
        assertEquals(cliente.token(), texto(detalle, "$.tarjetaToken"));
        assertEquals(cliente.codigo(), texto(detalle, "$.tarjetaCodigo"));
        assertEquals("Tarjeta de fidelidad", texto(detalle, "$.tarjetaNombre"));
        assertEquals("Corte gratis", texto(detalle, "$.premio"));
        assertEquals(1, numero(detalle, "$.sellosActuales"));
        assertEquals(10, numero(detalle, "$.sellosRequeridos"));
        assertEquals(false, booleano(detalle, "$.premioListo"));
        assertEquals(true, booleano(detalle, "$.programaActivo"));
        assertEquals(1, numero(detalle, "$.citasCount"));
        assertEquals(1, numero(detalle, "$.citas.length()"));
        assertEquals("COMPLETADA", texto(detalle, "$.citas[0].estado"));

        // Historial de sellos del dueño con actor, rol, fecha/hora y contexto.
        MvcResult historial = getCon(sesion, "/api/admin/clientes/" + cliente.id() + "/sellos");
        assertEquals(200, estado(historial), cuerpo(historial));
        assertEquals(1, numero(historial, "$.sellosActuales"));
        assertEquals(10, numero(historial, "$.sellosRequeridos"));
        assertEquals("Corte gratis", texto(historial, "$.premio"));
        assertEquals(false, booleano(historial, "$.premioListo"));
        assertEquals(true, booleano(historial, "$.programaActivo"));
        assertEquals(1, numero(historial, "$.eventos.length()"));
        assertEquals(eventoId, numero(historial, "$.eventos[0].id"));
        assertEquals("SELLO_CITA", texto(historial, "$.eventos[0].tipo"));
        assertEquals(1, numero(historial, "$.eventos[0].delta"));
        assertNull(ApiPruebaSoporte.jsonCrudo(historial, "$.eventos[0].motivo"));
        assertEquals("2026-12-21T10:10", texto(historial, "$.eventos[0].fecha"));
        assertEquals(citaId, numero(historial, "$.eventos[0].citaId"));
        assertEquals(corte.getId(), numero(historial, "$.eventos[0].servicioId"));
        assertEquals("Corte clásico", texto(historial, "$.eventos[0].servicioNombre"));
        assertEquals(leo.getId(), numero(historial, "$.eventos[0].barberoId"));
        assertEquals("Leo", texto(historial, "$.eventos[0].barberoNombre"));
        assertEquals(admin.getId(), numero(historial, "$.eventos[0].registradoPor.usuarioId"));
        assertEquals("Administrador Brooklyn", texto(historial, "$.eventos[0].registradoPor.nombre"));
        assertEquals("DUENO", texto(historial, "$.eventos[0].registradoPor.rol"));
        assertEquals("admin@brooklyn.pe", texto(historial, "$.eventos[0].registradoPor.correo"));

        // Repetir Finalizar → 409 y no duplica ni sello ni auditoría.
        MvcResult repetida = postCon(sesion, "/api/admin/citas/" + citaId + "/finalizar", null);
        assertEquals(409, estado(repetida), cuerpo(repetida));
        assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM evento_sello", Integer.class));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auditoria WHERE accion = 'sello.otorgar_cita'", Integer.class));
    }

    @Test
    void finalizarComoBarberoGeneraSelloConActorBarberoVisibleEnAdmin() throws Exception {
        var sesionDueno = sesionDueno();
        ClienteCreado cliente = crearCliente(sesionDueno, "Cliente de Leo", "987000002");
        long citaId = crearCitaManual(null, cliente, "2026-12-21T11:00");

        var sesionLeo = sesionLeo();
        assertEquals(200, estado(postCon(sesionLeo, "/api/barbero/citas/" + citaId + "/atender", null)));
        MvcResult finalizada = postCon(sesionLeo, "/api/barbero/citas/" + citaId + "/finalizar", null);
        assertEquals(200, estado(finalizada), cuerpo(finalizada));
        assertEquals("COMPLETADA", texto(finalizada, "$.estado"));
        String cuerpoFinalizada = cuerpo(finalizada);
        assertFalse(cuerpoFinalizada.contains("\"telefono\""), "la respuesta del barbero no lleva el teléfono del cliente");
        assertFalse(cuerpoFinalizada.contains("\"telefono\":"));
        assertFalse(cuerpoFinalizada.contains("987000002"));

        assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM evento_sello", Integer.class));
        assertEquals(usuarioLeo.getId(), jdbcTemplate.queryForObject("SELECT usuario_id FROM evento_sello", Long.class));
        assertEquals(usuarioLeo.getId(), jdbcTemplate.queryForObject(
                "SELECT usuario_id FROM auditoria WHERE accion = 'sello.otorgar_cita'", Long.class));

        MvcResult historial = getCon(sesionDueno, "/api/admin/clientes/" + cliente.id() + "/sellos");
        assertEquals(200, estado(historial), cuerpo(historial));
        assertEquals(1, numero(historial, "$.sellosActuales"));
        assertEquals("SELLO_CITA", texto(historial, "$.eventos[0].tipo"));
        assertEquals(1, numero(historial, "$.eventos[0].delta"));
        assertEquals("Corte clásico", texto(historial, "$.eventos[0].servicioNombre"));
        assertEquals("Leo", texto(historial, "$.eventos[0].barberoNombre"));
        assertEquals(usuarioLeo.getId(), numero(historial, "$.eventos[0].registradoPor.usuarioId"));
        assertEquals("Leo", texto(historial, "$.eventos[0].registradoPor.nombre"));
        assertEquals("BARBERO", texto(historial, "$.eventos[0].registradoPor.rol"));
        assertEquals("leo@brooklyn.pe", texto(historial, "$.eventos[0].registradoPor.correo"));
        assertEquals("2026-12-21T10:10", texto(historial, "$.eventos[0].fecha"));
    }

    @Test
    void programaInactivoNoSumaSelloAlFinalizar() throws Exception {
        fijarConfig(10, false);
        var sesion = sesionDueno();
        ClienteCreado cliente = crearCliente(sesion, "Cliente Pausa", "987000003");
        long citaId = crearCitaManual(null, cliente, "2026-12-21T11:00");

        assertEquals(200, estado(postCon(sesion, "/api/admin/citas/" + citaId + "/atender", null)));
        MvcResult finalizada = postCon(sesion, "/api/admin/citas/" + citaId + "/finalizar", null);
        assertEquals(200, estado(finalizada), cuerpo(finalizada));
        assertEquals("COMPLETADA", texto(finalizada, "$.estado"));

        assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM evento_sello", Integer.class));
        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auditoria WHERE accion = 'sello.otorgar_cita'", Integer.class));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auditoria WHERE accion = 'cita.finalizar'", Integer.class));

        MvcResult historial = getCon(sesion, "/api/admin/clientes/" + cliente.id() + "/sellos");
        assertEquals(200, estado(historial), cuerpo(historial));
        assertEquals(0, numero(historial, "$.sellosActuales"));
        assertEquals(false, booleano(historial, "$.programaActivo"));
        assertEquals(0, numero(historial, "$.eventos.length()"));
    }

    @Test
    void eventoDeSistemaDelBackfillSeMuestraSinActorYNoSeDuplica() throws Exception {
        var sesion = sesionDueno();
        ClienteCreado cliente = crearCliente(sesion, "Cliente Histórico", "987000004");
        var entidad = clienteRepository.findById(cliente.id()).orElseThrow();
        Cita historica = guardarCita(negocio, entidad, leo, corte,
                LocalDateTime.of(2026, 12, 20, 10, 0), EstadoCita.COMPLETADA);
        historica.setCompletadoEn(utc("2026-12-20T10:35"));
        citaRepository.saveAndFlush(historica);

        FidelidadBackfillService.Resultado resultado = backfillService.ejecutarBackfill();
        assertEquals(1, resultado.sellosHistoricosCreados());
        assertEquals(0, backfillService.ejecutarBackfill().sellosHistoricosCreados());

        MvcResult historial = getCon(sesion, "/api/admin/clientes/" + cliente.id() + "/sellos");
        assertEquals(200, estado(historial), cuerpo(historial));
        assertEquals(1, numero(historial, "$.sellosActuales"));
        assertEquals(1, numero(historial, "$.eventos.length()"));
        assertEquals("SELLO_CITA", texto(historial, "$.eventos[0].tipo"));
        assertEquals("2026-12-20T10:35", texto(historial, "$.eventos[0].fecha"));
        assertNull(ApiPruebaSoporte.jsonCrudo(historial, "$.eventos[0].registradoPor"),
                "evento de sistema/migración: registradoPor null (la UI muestra Sistema)");
        assertNull(jdbcTemplate.queryForObject("SELECT usuario_id FROM evento_sello", Long.class));
        assertNotNull(texto(historial, "$.eventos[0].servicioNombre"));
    }
}
