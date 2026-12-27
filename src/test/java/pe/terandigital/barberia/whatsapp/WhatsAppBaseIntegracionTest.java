package pe.terandigital.barberia.whatsapp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.publico.PublicoBaseIntegracionTest;
import pe.terandigital.barberia.service.CodigoWhatsAppService;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte.SesionPrueba;
import pe.terandigital.barberia.soporte.ProveedorWhatsAppFalso;

/**
 * Base de las pruebas de verificación de teléfono por WhatsApp: hereda el escenario público
 * (Brooklyn, Leo/Dani/Santi, reloj mutable en lunes 21/12/2026 10:10 Lima) y agrega el
 * proveedor falso en memoria y helpers de los endpoints de verificación/reenvío/confirmación.
 */
public abstract class WhatsAppBaseIntegracionTest extends PublicoBaseIntegracionTest {

    protected static final String MENSAJE_CODIGO_INVALIDO =
            CodigoWhatsAppService.MENSAJE_CODIGO_INVALIDO;
    protected static final String MENSAJE_VERIFICACION_NO_HABILITADA =
            "La verificación de teléfono por WhatsApp no está habilitada.";

    @Autowired
    protected ProveedorWhatsAppFalso fake;

    protected MvcResult reservarSimple(String telefono) throws Exception {
        return reservarValida(corte.getId(), leo.getId(), "2026-12-21T16:00", "Ana Pérez", telefono);
    }

    protected MvcResult reservarSimple(String telefono, String nombre, String inicio) throws Exception {
        return reservarValida(corte.getId(), leo.getId(), inicio, nombre, telefono);
    }

    protected String reservarYToken(String telefono) throws Exception {
        MvcResult resultado = reservarSimple(telefono);
        assertEquals(201, resultado.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(resultado));
        return ApiPruebaSoporte.json(resultado, "$.gestionToken");
    }

    protected MvcResult verificar(String token, String codigo) throws Exception {
        String cuerpo = codigo == null ? "{}" : "{\"codigo\":" + esc(codigo) + "}";
        return mockMvc.perform(post("/api/publico/citas/" + token + "/verificar-telefono")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cuerpo))
                .andReturn();
    }

    protected MvcResult reenviar(String token) throws Exception {
        return mockMvc.perform(post("/api/publico/citas/" + token + "/reenviar-codigo")).andReturn();
    }

    protected MvcResult detalle(String token) throws Exception {
        return mockMvc.perform(get("/api/publico/citas/" + token)).andReturn();
    }

    protected MvcResult confirmarDueno(Long citaId, SesionPrueba sesion) throws Exception {
        return ApiPruebaSoporte.postConSesion(
                mockMvc, "/api/admin/citas/" + citaId + "/confirmar", "{}", sesion);
    }

    protected MvcResult confirmarBarbero(Long citaId, SesionPrueba sesion) throws Exception {
        return ApiPruebaSoporte.postConSesion(
                mockMvc, "/api/barbero/citas/" + citaId + "/confirmar", "{}", sesion);
    }

    protected SesionPrueba sesionDuenoBrooklyn() throws Exception {
        return ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");
    }

    protected SesionPrueba sesionLeoBarbero() throws Exception {
        return ApiPruebaSoporte.iniciarSesion(mockMvc, "leo@brooklyn.pe", "Barbero2026!");
    }

    protected void esperarError(MvcResult resultado, int estado, String codigo, String parteMensaje)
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

    protected void esperarCodigoInvalido(MvcResult resultado) throws Exception {
        assertEquals(400, resultado.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(resultado));
        assertEquals(MENSAJE_CODIGO_INVALIDO, ApiPruebaSoporte.json(resultado, "$.mensaje"));
        assertFalse(ApiPruebaSoporte.cuerpo(resultado).contains("\"codigo\""));
    }

    protected Long clienteIdDeCita(Long citaId) {
        return jdbcTemplate.queryForObject(
                "SELECT cliente_id FROM cita WHERE id = ?", Long.class, citaId);
    }

    protected String codigoIncorrecto(String correcto) {
        return "000000".equals(correcto) ? "999999" : "000000";
    }

    protected String codigoActivoDeUltimaCita() {
        String codigo = fake.ultimoCodigo();
        assertNotNull(codigo, "el proveedor falso debe haber capturado el código");
        return codigo;
    }

    protected void assertAuditoriaSinSecretos(String codigo, String hash) {
        assertNotNull(codigo);
        List<String> registros = jdbcTemplate.queryForList(
                "SELECT COALESCE(datos_json, '') FROM auditoria WHERE negocio_id = ?",
                String.class, negocio.getId());
        for (String datos : registros) {
            assertFalse(datos.contains(codigo), "la auditoría no debe guardar el código OTP: " + datos);
            if (hash != null && !hash.isBlank()) {
                assertFalse(datos.contains(hash), "la auditoría no debe guardar el hash OTP: " + datos);
            }
            assertFalse(datos.contains("987654321"), "la auditoría no debe guardar el teléfono: " + datos);
        }
    }

    protected long segundosRetryAfter(MvcResult resultado) {
        String valor = resultado.getResponse().getHeader("Retry-After");
        assertNotNull(valor, "Retry-After debe estar presente");
        return Long.parseLong(valor);
    }

    protected String estadoCitaBd(Long citaId) {
        return jdbcTemplate.queryForObject("SELECT estado FROM cita WHERE id = ?", String.class, citaId);
    }

    protected String textoUltimoEnvio() {
        return fake.ultimoEnvio() == null ? null : fake.ultimoEnvio().plantilla();
    }
}
