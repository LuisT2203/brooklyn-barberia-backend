package pe.terandigital.barberia.fidelidad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.util.TiempoNegocio;
import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.model.Servicio;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte.SesionPrueba;
import pe.terandigital.barberia.soporte.BaseIntegracionTest;
import pe.terandigital.barberia.soporte.MutableClock;
import pe.terandigital.barberia.soporte.RelojMutableConfig;
import pe.terandigital.barberia.model.RolUsuario;
import pe.terandigital.barberia.model.Usuario;

/**
 * Escenario común de las pruebas de fidelidad: negocio Brooklyn con Leo/Dani/Santi activos
 * (usuarios de Leo y Dani), servicios activos e inactivo, horario demo, segundo negocio para
 * aislamiento y reloj mutable en lunes 21/12/2026 10:10 Lima. No crea configuración de
 * fidelidad ni clientes: cada prueba los crea por API o repositorio según lo que verifique.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(RelojMutableConfig.class)
public abstract class FidelidadBaseIntegracionTest extends BaseIntegracionTest {

    protected static final ZoneId LIMA = ZoneId.of("America/Lima");

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected MutableClock reloj;

    protected Negocio negocio;
    protected Usuario admin;
    protected Barbero leo;
    protected Barbero dani;
    protected Barbero santi;
    protected Barbero inactivo;
    protected Usuario usuarioLeo;
    protected Usuario usuarioDani;
    protected Servicio corte;
    protected Servicio fade;
    protected Servicio cejas;
    protected Servicio servicioInactivo;
    protected Negocio otroNegocio;
    protected Servicio servicioOtro;
    protected Barbero barberoOtro;

    @BeforeEach
    void prepararEscenarioFidelidad() {
        reloj.fijar(RelojMutableConfig.BASE);
        negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        admin = guardarAdminDemo(negocio);
        leo = guardarBarbero(negocio, "Leo", true, 1);
        dani = guardarBarbero(negocio, "Dani", true, 2);
        santi = guardarBarbero(negocio, "Santi", true, 3);
        inactivo = guardarBarbero(negocio, "Inactivo", false, 4);
        usuarioLeo = guardarUsuarioBarbero(negocio, leo, "leo@brooklyn.pe", "Barbero2026!", true);
        usuarioDani = guardarUsuarioBarbero(negocio, dani, "dani@brooklyn.pe", "Barbero2026!", true);
        guardarHorarioSemanalDemo(negocio, leo, dani, santi, inactivo);

        corte = guardarServicio(negocio, "Corte clásico", "25.00", 30, 1, true);
        fade = guardarServicio(negocio, "Corte fade", "30.00", 40, 2, true);
        cejas = guardarServicio(negocio, "Cejas", "10.00", 15, 3, true);
        servicioInactivo = guardarServicio(negocio, "Servicio viejo", "15.00", 20, 4, false);
        asignarDirecto(corte.getId(), leo.getId());
        asignarDirecto(corte.getId(), dani.getId());
        asignarDirecto(fade.getId(), leo.getId());
        asignarDirecto(fade.getId(), santi.getId());
        asignarDirecto(cejas.getId(), leo.getId());
        asignarDirecto(servicioInactivo.getId(), leo.getId());

        otroNegocio = guardarNegocio("otra", "Otra Barbería");
        guardarAdmin(otroNegocio, "admin@otra.pe", "OtraClave2026!", "Admin B", RolUsuario.DUENO, true);
        servicioOtro = guardarServicio(otroNegocio, "Afeitado", "18.00", 20, 1, true);
        barberoOtro = guardarBarbero(otroNegocio, "Mateo", true, 1);
        asignarDirecto(servicioOtro.getId(), barberoOtro.getId());
    }

    // ------------------------------------------------------------------ Helpers de sesión y API

    protected SesionPrueba sesionDueno() throws Exception {
        return ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");
    }

    protected SesionPrueba sesionLeo() throws Exception {
        return ApiPruebaSoporte.iniciarSesion(mockMvc, "leo@brooklyn.pe", "Barbero2026!");
    }

    protected SesionPrueba sesionOtroDueno() throws Exception {
        return ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@otra.pe", "OtraClave2026!");
    }

    protected MvcResult getCon(SesionPrueba sesion, String ruta) throws Exception {
        return mockMvc.perform(get(ruta).session(sesion.sesion())).andReturn();
    }

    protected MvcResult postCon(SesionPrueba sesion, String ruta, String cuerpo) throws Exception {
        return ApiPruebaSoporte.postConSesion(mockMvc, ruta, cuerpo, sesion);
    }

    protected MvcResult putCon(SesionPrueba sesion, String ruta, String cuerpo) throws Exception {
        return ApiPruebaSoporte.putConSesion(mockMvc, ruta, cuerpo, sesion);
    }

    protected MvcResult postPublico(String ruta, String cuerpo) throws Exception {
        return mockMvc.perform(post(ruta).contentType(MediaType.APPLICATION_JSON).content(cuerpo)).andReturn();
    }

    protected MvcResult getPublico(String ruta) throws Exception {
        return mockMvc.perform(get(ruta)).andReturn();
    }

    protected MvcResult postPublicoDesdeIp(String ruta, String cuerpo, String ip) throws Exception {
        return mockMvc.perform(post(ruta)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cuerpo)
                        .with(req -> {
                            req.setRemoteAddr(ip);
                            return req;
                        }))
                .andReturn();
    }

    protected MvcResult getPublicoDesdeIp(String ruta, String ip) throws Exception {
        return mockMvc.perform(get(ruta).with(req -> {
                    req.setRemoteAddr(ip);
                    return req;
                }))
                .andReturn();
    }

    // ------------------------------------------------------------------ Helpers de dominio

    protected record ClienteCreado(long id, String nombre, String telefono, String token, String codigo) {
    }

    /** Alta de cliente por el panel (genera token/código) y lectura de su ficha. */
    protected ClienteCreado crearCliente(SesionPrueba sesionDueno, String nombre, String telefono)
            throws Exception {
        MvcResult creado = postCon(sesionDueno, "/api/admin/clientes",
                jsonCliente(nombre, telefono, null));
        assertEquals(201, creado.getResponse().getStatus(), cuerpo(creado));
        long id = numero(creado, "$.id");
        MvcResult detalle = getCon(sesionDueno, "/api/admin/clientes/" + id);
        assertEquals(200, detalle.getResponse().getStatus(), cuerpo(detalle));
        return new ClienteCreado(
                id,
                ApiPruebaSoporte.json(detalle, "$.nombre"),
                ApiPruebaSoporte.json(detalle, "$.telefono"),
                ApiPruebaSoporte.json(detalle, "$.tarjetaToken"),
                ApiPruebaSoporte.json(detalle, "$.tarjetaCodigo"));
    }

    protected static String jsonCliente(String nombre, String telefono, Boolean aceptaDatos) {
        return "{"
                + "\"nombre\":" + esc(nombre) + ","
                + "\"telefono\":" + esc(telefono)
                + (aceptaDatos == null ? "" : ",\"aceptaDatos\":" + aceptaDatos)
                + "}";
    }

    protected static String jsonQuieroTarjeta(String nombre, String telefono, Boolean aceptaDatos) {
        return "{"
                + "\"nombre\":" + esc(nombre) + ","
                + "\"telefono\":" + esc(telefono) + ","
                + "\"aceptaDatos\":" + (aceptaDatos == null ? "null" : aceptaDatos)
                + "}";
    }

    protected static String jsonVisitaAdmin(Long servicioId, Long barberoId, String clave) {
        return "{"
                + "\"servicioId\":" + (servicioId == null ? "null" : servicioId) + ","
                + "\"barberoId\":" + (barberoId == null ? "null" : barberoId) + ","
                + "\"claveIdempotencia\":" + esc(clave)
                + "}";
    }

    protected static String jsonVisitaBarbero(Long servicioId, String clave) {
        return "{"
                + "\"servicioId\":" + (servicioId == null ? "null" : servicioId) + ","
                + "\"claveIdempotencia\":" + esc(clave)
                + "}";
    }

    protected static String jsonAjuste(Integer delta, String motivo) {
        return "{\"delta\":" + (delta == null ? "null" : delta) + ",\"motivo\":" + esc(motivo) + "}";
    }

    protected static String jsonBuscar(String codigo, String token) {
        return "{"
                + "\"codigo\":" + esc(codigo) + ","
                + "\"token\":" + esc(token)
                + "}";
    }

    protected static String jsonReserva(
            Long servicioId, Long barberoId, String inicio, String nombre, String telefono, Boolean aceptaDatos) {
        return "{"
                + "\"servicioId\":" + (servicioId == null ? "null" : servicioId) + ","
                + "\"barberoId\":" + (barberoId == null ? "null" : barberoId) + ","
                + "\"inicio\":" + esc(inicio) + ","
                + "\"nombre\":" + esc(nombre) + ","
                + "\"telefono\":" + esc(telefono) + ","
                + "\"aceptaDatos\":" + (aceptaDatos == null ? "null" : aceptaDatos)
                + "}";
    }

    protected static String jsonFidelidad(String nombre, Integer sellosRequeridos, String premio, Boolean activa) {
        return "{"
                + "\"nombre\":" + esc(nombre) + ","
                + "\"sellosRequeridos\":" + (sellosRequeridos == null ? "null" : sellosRequeridos) + ","
                + "\"premio\":" + esc(premio) + ","
                + "\"activa\":" + (activa == null ? "null" : activa)
                + "}";
    }

    protected static String esc(String texto) {
        return texto == null ? "null" : "\"" + texto.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    protected static int estado(MvcResult resultado) {
        return resultado.getResponse().getStatus();
    }

    protected static String cuerpo(MvcResult resultado) throws Exception {
        return ApiPruebaSoporte.cuerpo(resultado);
    }

    protected static String texto(MvcResult resultado, String ruta) throws Exception {
        return ApiPruebaSoporte.json(resultado, ruta);
    }

    protected static long numero(MvcResult resultado, String ruta) throws Exception {
        return ((Number) ApiPruebaSoporte.jsonCrudo(resultado, ruta)).longValue();
    }

    protected static boolean booleano(MvcResult resultado, String ruta) throws Exception {
        return (Boolean) ApiPruebaSoporte.jsonCrudo(resultado, ruta);
    }

    protected static Instant utc(String isoLocal) {
        return TiempoNegocio.aUtc(LocalDateTime.parse(isoLocal), LIMA);
    }

    protected static void assertTokenValido(String token) {
        assertNotNull(token, "token de tarjeta");
        assertEquals(true, token.matches("^[A-Za-z0-9_-]{43}$"), "token base64url de 43 chars: " + token);
    }

    protected static void assertCodigoValido(String codigo) {
        assertNotNull(codigo, "código de tarjeta");
        assertEquals(true, codigo.matches("^[ABCDEFGHJKMNPQRSTUVWXYZ23456789]{6}$"),
                "código de 6 chars sin ambiguos: " + codigo);
    }

    protected void fijarConfig(Integer sellosRequeridos, Boolean activa) throws Exception {
        SesionPrueba sesion = sesionDueno();
        MvcResult actual = getCon(sesion, "/api/admin/fidelidad");
        String nombre = actual.getResponse().getStatus() == 200
                ? texto(actual, "$.nombre") : "Tarjeta de fidelidad";
        String premio = actual.getResponse().getStatus() == 200
                ? texto(actual, "$.premio") : "Corte gratis";
        int sellos = sellosRequeridos != null ? sellosRequeridos : 10;
        boolean flag = activa != null ? activa : true;
        MvcResult r = putCon(sesion, "/api/admin/fidelidad", jsonFidelidad(nombre, sellos, premio, flag));
        assertEquals(200, estado(r), cuerpo(r));
    }
}
