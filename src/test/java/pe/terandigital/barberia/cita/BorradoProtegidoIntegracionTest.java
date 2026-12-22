package pe.terandigital.barberia.cita;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.model.Servicio;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte.SesionPrueba;
import pe.terandigital.barberia.soporte.BaseIntegracionTest;

import pe.terandigital.barberia.model.EstadoCita;
/**
 * Protección de borrado: un servicio o barbero con citas asociadas responde 409 con mensaje claro;
 * sin citas se borra con 204.
 */
@SpringBootTest
@AutoConfigureMockMvc
class BorradoProtegidoIntegracionTest extends BaseIntegracionTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void servicioConCitasNoSeBorraYOtroSinCitasSi() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocio);
        Barbero leo = guardarBarbero(negocio, "Leo", true, 1);
        Servicio conCitas = guardarServicio(negocio, "Corte clásico", "25.00", 30, 1, true);
        Servicio sinCitas = guardarServicio(negocio, "Cejas", "10.00", 15, 2, true);
        asignarDirecto(conCitas.getId(), leo.getId());
        guardarHorarioSemanalDemo(negocio, leo);
        Cliente cliente = guardarCliente(negocio, "Juan P.", "900000001");
        guardarCita(negocio, cliente, leo, conCitas, LocalDateTime.of(2026, 12, 22, 10, 0), EstadoCita.CONFIRMADA);

        SesionPrueba sesion = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");

        MvcResult protegido = ApiPruebaSoporte.deleteConSesion(
                mockMvc, "/api/admin/servicios/" + conCitas.getId(), sesion);
        assertEquals(409, protegido.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(protegido));
        String mensaje = ApiPruebaSoporte.json(protegido, "$.mensaje");
        assertTrue(mensaje.contains("Corte clásico") && mensaje.contains("citas asociadas"), mensaje);
        assertTrue(servicioRepository.findById(conCitas.getId()).isPresent());
        assertEquals(1, citaRepository.count(), "la cita asociada sigue existiendo");

        MvcResult borrado = ApiPruebaSoporte.deleteConSesion(
                mockMvc, "/api/admin/servicios/" + sinCitas.getId(), sesion);
        assertEquals(204, borrado.getResponse().getStatus());
        assertTrue(servicioRepository.findById(sinCitas.getId()).isEmpty());
        // El borrado del servicio con citas sigue protegido tras el intento fallido.
        assertEquals(409, ApiPruebaSoporte.deleteConSesion(
                mockMvc, "/api/admin/servicios/" + conCitas.getId(), sesion).getResponse().getStatus());
    }

    @Test
    void barberoConCitasNoSeBorraYSinCitasSi() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocio);
        Barbero conCitas = guardarBarbero(negocio, "Leo", true, 1);
        Barbero sinCitas = guardarBarbero(negocio, "Santi", true, 2);
        Servicio servicio = guardarServicio(negocio, "Corte clásico", "25.00", 30, 1, true);
        asignarDirecto(servicio.getId(), conCitas.getId());
        guardarHorarioSemanalDemo(negocio, conCitas, sinCitas);
        Cliente cliente = guardarCliente(negocio, "Juan P.", "900000001");
        guardarCita(negocio, cliente, conCitas, servicio, LocalDateTime.of(2026, 12, 22, 10, 0), EstadoCita.CONFIRMADA);

        SesionPrueba sesion = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");

        MvcResult protegido = ApiPruebaSoporte.deleteConSesion(
                mockMvc, "/api/admin/barberos/" + conCitas.getId(), sesion);
        assertEquals(409, protegido.getResponse().getStatus(), ApiPruebaSoporte.cuerpo(protegido));
        String mensaje = ApiPruebaSoporte.json(protegido, "$.mensaje");
        assertTrue(mensaje.contains("Leo") && mensaje.contains("citas asociadas"), mensaje);
        assertTrue(barberoRepository.findById(conCitas.getId()).isPresent());
        assertEquals(1, citaRepository.count());

        MvcResult borrado = ApiPruebaSoporte.deleteConSesion(
                mockMvc, "/api/admin/barberos/" + sinCitas.getId(), sesion);
        assertEquals(204, borrado.getResponse().getStatus());
        assertFalse(barberoRepository.findById(sinCitas.getId()).isPresent());
        // En cascada se fueron su horario y sus vínculos, pero no la cita ni el barbero con citas.
        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM horario_barbero WHERE barbero_id = ?", Integer.class, sinCitas.getId()));
        assertEquals(1, citaRepository.count());
        assertTrue(barberoRepository.findById(conCitas.getId()).isPresent());
    }
}
