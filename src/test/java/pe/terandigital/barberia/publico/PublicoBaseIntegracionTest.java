package pe.terandigital.barberia.publico;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.time.LocalDateTime;
import java.time.ZoneId;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import pe.terandigital.barberia.util.TiempoNegocio;
import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.model.Servicio;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.BaseIntegracionTest;
import pe.terandigital.barberia.soporte.MutableClock;
import pe.terandigital.barberia.soporte.RelojMutableConfig;

/**
 * Escenario común de las pruebas de reserva pública: negocio Brooklyn con horario demo
 * (Lun–Sáb 10:00–21:00, Dom 10:00–15:00), Leo/Dani/Santi activos, un barbero y un servicio
 * inactivos, y un segundo negocio para aislamiento. Reloj mutable en lunes 21/12/2026 10:10 Lima.
 */
public abstract class PublicoBaseIntegracionTest extends BaseIntegracionTest {

    protected static final ZoneId LIMA = ZoneId.of("America/Lima");

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected MutableClock reloj;

    protected Negocio negocio;
    protected Barbero leo;
    protected Barbero dani;
    protected Barbero santi;
    protected Barbero inactivo;
    protected Servicio corte;
    protected Servicio fade;
    protected Servicio cejas;
    protected Servicio servicioInactivo;
    protected Negocio otroNegocio;
    protected Servicio servicioOtro;
    protected Barbero barberoOtro;

    @BeforeEach
    void reiniciarRelojYPrepararEscenario() {
        reloj.fijar(RelojMutableConfig.BASE);
        negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocio);
        leo = guardarBarbero(negocio, "Leo", true, 1);
        dani = guardarBarbero(negocio, "Dani", true, 2);
        santi = guardarBarbero(negocio, "Santi", true, 3);
        inactivo = guardarBarbero(negocio, "Inactivo", false, 4);
        guardarUsuarioBarbero(negocio, leo, "leo@brooklyn.pe", "Barbero2026!", true);
        guardarHorarioSemanalDemo(negocio, leo, dani, santi, inactivo);

        corte = guardarServicio(negocio, "Corte clásico", "25.00", 30, 1, true);
        fade = guardarServicio(negocio, "Corte fade", "30.00", 40, 2, true);
        cejas = guardarServicio(negocio, "Cejas", "10.00", 15, 3, true);
        servicioInactivo = guardarServicio(negocio, "Servicio viejo", "15.00", 20, 4, false);
        // corte: Leo, Dani e Inactivo; fade: Leo y Santi (Dani no habilitado); cejas: Leo.
        asignarDirecto(corte.getId(), leo.getId());
        asignarDirecto(corte.getId(), dani.getId());
        asignarDirecto(corte.getId(), inactivo.getId());
        asignarDirecto(fade.getId(), leo.getId());
        asignarDirecto(fade.getId(), santi.getId());
        asignarDirecto(cejas.getId(), leo.getId());
        asignarDirecto(servicioInactivo.getId(), leo.getId());

        otroNegocio = guardarNegocio("otra", "Otra Barbería");
        servicioOtro = guardarServicio(otroNegocio, "Afeitado", "18.00", 20, 1, true);
        barberoOtro = guardarBarbero(otroNegocio, "Mateo", true, 1);
        asignarDirecto(servicioOtro.getId(), barberoOtro.getId());
    }

    protected static String esc(String texto) {
        return texto == null ? "null" : "\"" + texto.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    protected static String jsonReserva(
            Long servicioId,
            Long barberoId,
            String inicio,
            String nombre,
            String telefono,
            Boolean aceptaDatos) {
        return "{"
                + "\"servicioId\":" + (servicioId == null ? "null" : servicioId) + ","
                + "\"barberoId\":" + (barberoId == null ? "null" : barberoId) + ","
                + "\"inicio\":" + esc(inicio) + ","
                + "\"nombre\":" + esc(nombre) + ","
                + "\"telefono\":" + esc(telefono) + ","
                + "\"aceptaDatos\":" + (aceptaDatos == null ? "null" : aceptaDatos)
                + "}";
    }

    protected MockHttpServletRequestBuilder postJsonPublico(String ruta, String cuerpo) {
        return post(ruta).contentType(MediaType.APPLICATION_JSON).content(cuerpo);
    }

    protected MvcResult reservar(
            Long servicioId,
            Long barberoId,
            String inicio,
            String nombre,
            String telefono,
            Boolean aceptaDatos) throws Exception {
        return mockMvc.perform(postJsonPublico(
                        "/api/publico/b/brooklyn/citas",
                        jsonReserva(servicioId, barberoId, inicio, nombre, telefono, aceptaDatos)))
                .andReturn();
    }

    protected MvcResult reservarValida(
            Long servicioId, Long barberoId, String inicio, String nombre, String telefono) throws Exception {
        return reservar(servicioId, barberoId, inicio, nombre, telefono, true);
    }

    /** Crea una reserva pública válida y devuelve su token de gestión. */
    protected String crearReservaYToken(
            Long servicioId, Long barberoId, String inicio, String nombre, String telefono) throws Exception {
        MvcResult resultado = reservarValida(servicioId, barberoId, inicio, nombre, telefono);
        if (resultado.getResponse().getStatus() != 201) {
            throw new IllegalStateException("Se esperaba 201 al preparar la reserva y fue "
                    + resultado.getResponse().getStatus() + ": " + ApiPruebaSoporte.cuerpo(resultado));
        }
        return ApiPruebaSoporte.json(resultado, "$.gestionToken");
    }

    protected String tokenDeUltimaCita() {
        return jdbcTemplate.queryForObject(
                "SELECT gestion_token FROM cita ORDER BY id DESC LIMIT 1", String.class);
    }

    protected Long idUltimaCita() {
        return jdbcTemplate.queryForObject("SELECT id FROM cita ORDER BY id DESC LIMIT 1", Long.class);
    }

    protected static LocalDateTime local(String iso) {
        return LocalDateTime.parse(iso);
    }

    protected static java.time.Instant utc(String isoLocal) {
        return TiempoNegocio.aUtc(LocalDateTime.parse(isoLocal), LIMA);
    }

    protected java.time.Instant instanteLocal(String isoLocal) {
        return utc(isoLocal);
    }

    protected MvcResult getPublico(String ruta) throws Exception {
        return mockMvc.perform(get(ruta)).andReturn();
    }
}
