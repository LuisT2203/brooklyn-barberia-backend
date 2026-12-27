package pe.terandigital.barberia.whatsapp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import pe.terandigital.barberia.config.WhatsAppProperties;
import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.repository.EventoWhatsAppRepository;
import pe.terandigital.barberia.repository.NotificacionRepository;
import pe.terandigital.barberia.service.ExpiracionCitasService;
import pe.terandigital.barberia.service.NotificacionService;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte.SesionPrueba;

/**
 * Base de las pruebas de notificaciones/outbox y webhook: hereda el escenario público y suma
 * helpers para crear citas públicas confirmadas con teléfono ya verificado, consultar el outbox
 * y despachar notificaciones directamente (sin scheduler en perfil test).
 */
public abstract class NotificacionBaseIntegracionTest extends WhatsAppBaseIntegracionTest {

    protected static final JsonMapper JSON = new JsonMapper();

    @Autowired
    protected NotificacionService notificacionService;

    @Autowired
    protected NotificacionRepository notificacionRepository;

    @Autowired
    protected EventoWhatsAppRepository eventoWhatsAppRepository;

    @Autowired
    protected ExpiracionCitasService expiracionCitasService;

    @Autowired
    protected WhatsAppProperties whatsappProperties;

    protected record DatosNotif(List<String> parametrosCuerpo, String parametroBotonUrl) {
    }

    protected Cliente crearClienteVerificado(String nombre, String telefono) {
        Cliente cliente = guardarCliente(negocio, nombre, telefono);
        cliente.marcarTelefonoVerificado(Instant.parse("2026-12-20T15:00:00Z"));
        return clienteRepository.saveAndFlush(cliente);
    }

    protected MvcResult reservarConClienteVerificado(String nombre, String telefono, String inicio)
            throws Exception {
        crearClienteVerificado(nombre, telefono);
        return reservarValida(corte.getId(), leo.getId(), inicio, nombre, telefono);
    }

    protected long reservarYConfirmarComoDueno(String nombre, String telefono, String inicio)
            throws Exception {
        MvcResult reserva = reservarConClienteVerificado(nombre, telefono, inicio);
        assertEquals(201, reserva.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(reserva));
        long citaId = idUltimaCita();
        MvcResult confirmada = confirmarDueno(citaId, sesionDuenoBrooklyn());
        assertEquals(200, confirmada.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(confirmada));
        assertEquals("CONFIRMADA", ApiPruebaSoporte.json(confirmada, "$.estado"));
        return citaId;
    }

    protected long reservarYConfirmarComoBarbero(String nombre, String telefono, String inicio)
            throws Exception {
        MvcResult reserva = reservarConClienteVerificado(nombre, telefono, inicio);
        assertEquals(201, reserva.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(reserva));
        long citaId = idUltimaCita();
        MvcResult confirmada = confirmarBarbero(citaId, sesionLeoBarbero());
        assertEquals(200, confirmada.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(confirmada));
        assertEquals("CONFIRMADA", ApiPruebaSoporte.json(confirmada, "$.estado"));
        return citaId;
    }

    protected List<String> tiposNotificaciones(long citaId) {
        return jdbcTemplate.queryForList(
                "SELECT tipo FROM notificacion WHERE cita_id = ? ORDER BY id", String.class, citaId);
    }

    protected List<Map<String, Object>> notificacionesResumen(long citaId) {
        return jdbcTemplate.queryForList(
                "SELECT id, tipo, estado, intentos, programado_para, idempotency_key, proveedor "
                        + "FROM notificacion WHERE cita_id = ? ORDER BY id",
                citaId);
    }

    protected int contarNotificaciones(long citaId) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM notificacion WHERE cita_id = ?", Integer.class, citaId);
    }

    protected int contarNotificacionesPorEstado(long citaId, String estado) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM notificacion WHERE cita_id = ? AND estado = ?",
                Integer.class, citaId, estado);
    }

    protected String estadoPorClave(String idempotencyKey) {
        return jdbcTemplate.queryForObject(
                "SELECT estado FROM notificacion WHERE idempotency_key = ?",
                String.class, idempotencyKey);
    }

    protected String plantillaPorClave(String idempotencyKey) {
        return jdbcTemplate.queryForObject(
                "SELECT plantilla FROM notificacion WHERE idempotency_key = ?",
                String.class, idempotencyKey);
    }

    protected String datosJsonPorClave(String idempotencyKey) {
        return jdbcTemplate.queryForObject(
                "SELECT datos_json FROM notificacion WHERE idempotency_key = ?",
                String.class, idempotencyKey);
    }

    protected LocalDateTime programadoParaPorClave(String idempotencyKey) {
        return jdbcTemplate.queryForObject(
                "SELECT programado_para FROM notificacion WHERE idempotency_key = ?",
                LocalDateTime.class, idempotencyKey);
    }

    protected LocalDateTime enviadoEnPorClave(String idempotencyKey) {
        return jdbcTemplate.queryForObject(
                "SELECT enviado_en FROM notificacion WHERE idempotency_key = ?",
                LocalDateTime.class, idempotencyKey);
    }

    protected int intentosPorClave(String idempotencyKey) {
        return jdbcTemplate.queryForObject(
                "SELECT intentos FROM notificacion WHERE idempotency_key = ?",
                Integer.class, idempotencyKey);
    }

    protected String errorPorClave(String idempotencyKey) {
        return jdbcTemplate.queryForObject(
                "SELECT error FROM notificacion WHERE idempotency_key = ?",
                String.class, idempotencyKey);
    }

    protected String proveedorMessageIdPorClave(String idempotencyKey) {
        return jdbcTemplate.queryForObject(
                "SELECT proveedor_message_id FROM notificacion WHERE idempotency_key = ?",
                String.class, idempotencyKey);
    }

    protected String wamidPorClave(String idempotencyKey) {
        return jdbcTemplate.queryForObject(
                "SELECT wamid FROM notificacion WHERE idempotency_key = ?",
                String.class, idempotencyKey);
    }

    protected DatosNotif leerDatosNotif(String datosJson) {
        JsonNode raiz = JSON.readTree(datosJson);
        List<String> parametros = new ArrayList<>();
        JsonNode lista = raiz.get("parametrosCuerpo");
        for (int i = 0; lista != null && i < lista.size(); i++) {
            parametros.add(lista.get(i).asString());
        }
        JsonNode boton = raiz.get("parametroBotonUrl");
        return new DatosNotif(
                List.copyOf(parametros),
                boton == null || boton.isNull() ? null : boton.asString(null));
    }

    protected int contarAuditoria(String accion) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auditoria WHERE accion = ?", Integer.class, accion);
    }

    protected String datosAuditoria(String accion) {
        List<String> datos = jdbcTemplate.queryForList(
                "SELECT datos_json FROM auditoria WHERE accion = ? ORDER BY id DESC",
                String.class, accion);
        return datos.isEmpty() ? null : datos.get(0);
    }

    protected long insertarNotificacionPendienteManual(
            long citaId, String tipo, String plantilla, String idempotencyKey, Instant programadoPara) {
        List<Long> idsCliente = jdbcTemplate.queryForList(
                "SELECT cliente_id FROM cita WHERE id = ?", Long.class, citaId);
        long clienteId = idsCliente.get(0);
        String telefono = jdbcTemplate.queryForObject(
                "SELECT telefono_e164 FROM cliente WHERE id = ?", String.class, clienteId);
        String datos = "{\"parametrosCuerpo\":[\"Ana Pérez\",\"Brooklyn Barbería 2.0\",\"Corte clásico\","
                + "\"23/12/2026 12:00\",\"Leo\"],\"parametroBotonUrl\":\"tokenManual\"}";
        LocalDateTime momento = LocalDateTime.ofInstant(programadoPara, ZoneOffset.UTC);
        jdbcTemplate.update("""
                INSERT INTO notificacion (negocio_id, cita_id, cliente_id, tipo, plantilla, idioma,
                    telefono_e164, datos_json, programado_para, estado, intentos, proveedor,
                    idempotency_key, creado_en, actualizado_en)
                VALUES (?, ?, ?, ?, ?, 'es_PE', ?, ?, ?, 'PENDIENTE', 0, 'FAKE', ?, ?, ?)
                """,
                negocio.getId(), citaId, clienteId, tipo, plantilla, telefono, datos,
                momento, idempotencyKey, momento, momento);
        return jdbcTemplate.queryForObject(
                "SELECT id FROM notificacion WHERE idempotency_key = ?", Long.class, idempotencyKey);
    }

    protected long idNotificacionPorClave(String idempotencyKey) {
        Long id = jdbcTemplate.queryForObject(
                "SELECT id FROM notificacion WHERE idempotency_key = ?", Long.class, idempotencyKey);
        assertNotNull(id);
        return id;
    }
}
