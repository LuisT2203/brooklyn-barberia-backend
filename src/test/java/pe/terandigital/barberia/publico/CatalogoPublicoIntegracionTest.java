package pe.terandigital.barberia.publico;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.model.Servicio;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.BaseIntegracionTest;

@SpringBootTest
@AutoConfigureMockMvc
class CatalogoPublicoIntegracionTest extends BaseIntegracionTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void catalogoPublicoSinAuthSoloActivosYSinCamposInternos() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        negocio.setEmailContacto("hola@brooklyn.pe");
        negocio.setInstagramUrl("https://www.instagram.com/brooklynbarberia2.0/");
        negocio.setLogoUrl("https://ejemplo.pe/logo.png");
        negocio.setAgendaPublicaActiva(false);
        negocio.setAntelacionMinimaMin(45);
        negocio.setHorizonteDias(14);
        negocio.setGranularidadMin(60);
        negocioRepository.saveAndFlush(negocio);
        guardarHorarioSemanalDemo(negocio);

        Servicio fade = guardarServicio(negocio, "Corte fade", "30.00", 40, 1, true);
        Servicio clasico = guardarServicio(negocio, "Corte clásico", "25.00", 30, 2, true);
        Servicio cejas = guardarServicio(negocio, "Cejas", "10.00", 15, 3, true);
        Servicio barba = guardarServicio(negocio, "Barba", "20.00", 25, 4, false);

        Barbero leo = guardarBarbero(negocio, "Leo", true, 1);
        Barbero santi = guardarBarbero(negocio, "Santi", true, 2);
        Barbero dani = guardarBarbero(negocio, "Dani", false, 0);

        asignarDirecto(fade.getId(), leo.getId());
        asignarDirecto(fade.getId(), dani.getId()); // barbero inactivo: no debe salir
        asignarDirecto(clasico.getId(), leo.getId());
        asignarDirecto(clasico.getId(), santi.getId());
        asignarDirecto(barba.getId(), leo.getId()); // servicio inactivo: no debe salir

        // Negocio B con sus propios datos para confirmar aislamiento por slug.
        Negocio otro = guardarNegocio("otra", "Otra Barbería");
        Servicio servicioOtro = guardarServicio(otro, "Afeitado clásico", "18.00", 20, 1, true);
        Barbero barberoOtro = guardarBarbero(otro, "Mateo", true, 1);
        asignarDirecto(servicioOtro.getId(), barberoOtro.getId());

        // Sin sesión ni CSRF: 200 JSON.
        MvcResult resultado = mockMvc.perform(get("/api/publico/b/brooklyn/catalogo"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.negocio.slug").value("brooklyn"))
                .andExpect(jsonPath("$.negocio.nombre").value("Brooklyn Barbería 2.0"))
                .andExpect(jsonPath("$.negocio.direccion").value("Jr. Castilla 893, Magdalena del Mar, Lima"))
                .andExpect(jsonPath("$.negocio.telefono").value("+51912559429"))
                .andExpect(jsonPath("$.negocio.colorMarca").value("#C8FF3D"))
                .andExpect(jsonPath("$.negocio.logoUrl").value("https://ejemplo.pe/logo.png"))
                .andExpect(jsonPath("$.negocio.emailContacto").value("hola@brooklyn.pe"))
                .andExpect(jsonPath("$.negocio.agendaPublicaActiva").value(false))
                .andExpect(jsonPath("$.negocio.antelacionMinimaMin").value(45))
                .andExpect(jsonPath("$.negocio.horizonteDias").value(14))
                .andExpect(jsonPath("$.negocio.granularidadMin").value(60))
                .andExpect(jsonPath("$.negocio.horario", hasSize(7)))
                .andExpect(jsonPath("$.negocio.horario[0].diaSemana").value(1))
                .andExpect(jsonPath("$.negocio.horario[0].horaInicio").value("10:00"))
                .andExpect(jsonPath("$.negocio.horario[0].horaFin").value("21:00"))
                .andExpect(jsonPath("$.negocio.horario[6].diaSemana").value(7))
                .andExpect(jsonPath("$.negocio.horario[6].horaInicio").value("10:00"))
                .andExpect(jsonPath("$.negocio.horario[6].horaFin").value("15:00"))
                .andExpect(jsonPath("$.negocio.retencionMin").doesNotExist())
                .andExpect(jsonPath("$.negocio.ventanaCancelacionMin").doesNotExist())
                .andExpect(jsonPath("$.negocio.maxCitasActivasTelefono").doesNotExist())
                .andExpect(jsonPath("$.negocio.id").doesNotExist())
                .andExpect(jsonPath("$.negocio.creadoEn").doesNotExist())
                .andExpect(jsonPath("$.negocio.actualizadoEn").doesNotExist())
                .andExpect(jsonPath("$.negocio.contrasenaHash").doesNotExist())
                // Fidelidad pública por defecto (sin configuración previa): solo datos del programa.
                .andExpect(jsonPath("$.fidelidad.activa").value(true))
                .andExpect(jsonPath("$.fidelidad.nombre").value("Tarjeta de fidelidad"))
                .andExpect(jsonPath("$.fidelidad.sellosRequeridos").value(10))
                .andExpect(jsonPath("$.fidelidad.premio").value("Corte gratis"))
                .andExpect(jsonPath("$.fidelidad.clientes").doesNotExist())
                .andExpect(jsonPath("$.fidelidad.sellos").doesNotExist())
                // Solo servicios activos, ordenados por orden.
                .andExpect(jsonPath("$.servicios", hasSize(3)))
                .andExpect(jsonPath("$.servicios[*].nombre", contains("Corte fade", "Corte clásico", "Cejas")))
                .andExpect(jsonPath("$.servicios[0].id").value(fade.getId()))
                .andExpect(jsonPath("$.servicios[0].precio").value(30.0))
                .andExpect(jsonPath("$.servicios[0].duracionMin").value(40))
                .andExpect(jsonPath("$.servicios[0].orden").value(1))
                .andExpect(jsonPath("$.servicios[0].barberosIds", contains(leo.getId().intValue())))
                .andExpect(jsonPath("$.servicios[0].activo").doesNotExist())
                .andExpect(jsonPath("$.servicios[0].negocioId").doesNotExist())
                .andExpect(jsonPath("$.servicios[0].creadoEn").doesNotExist())
                .andExpect(jsonPath("$.servicios[1].id").value(clasico.getId()))
                .andExpect(jsonPath("$.servicios[1].barberosIds",
                        containsInAnyOrder(leo.getId().intValue(), santi.getId().intValue())))
                .andExpect(jsonPath("$.servicios[2].id").value(cejas.getId()))
                .andExpect(jsonPath("$.servicios[2].barberosIds", hasSize(0)))
                // Solo barberos activos, ordenados por orden y nombre.
                .andExpect(jsonPath("$.barberos", hasSize(2)))
                .andExpect(jsonPath("$.barberos[*].nombre", contains("Leo", "Santi")))
                .andExpect(jsonPath("$.barberos[0].id").value(leo.getId()))
                .andExpect(jsonPath("$.barberos[0].serviciosIds", contains(fade.getId().intValue(), clasico.getId().intValue())))
                .andExpect(jsonPath("$.barberos[0].activo").doesNotExist())
                .andExpect(jsonPath("$.barberos[0].negocioId").doesNotExist())
                .andExpect(jsonPath("$.barberos[0].correo").doesNotExist())
                .andExpect(jsonPath("$.barberos[1].id").value(santi.getId()))
                .andExpect(jsonPath("$.barberos[1].serviciosIds", contains(clasico.getId().intValue())))
                .andReturn();

        String cuerpo = ApiPruebaSoporte.cuerpo(resultado);
        assertFalse(cuerpo.contains("Barba"), "el servicio inactivo no debe aparecer");
        assertFalse(cuerpo.contains("Dani"), "el barbero inactivo no debe aparecer");
        assertFalse(cuerpo.contains("Mateo"), "los datos de otro negocio no deben aparecer");
        assertFalse(cuerpo.contains("contrasena") || cuerpo.contains("$2"), "sin hashes ni contraseñas");
        List<Integer> idsFade = ApiPruebaSoporte.jsonCrudo(resultado, "$.servicios[0].barberosIds");
        assertEquals(List.of(leo.getId().intValue()), idsFade);

        // El otro negocio solo se ve a sí mismo.
        mockMvc.perform(get("/api/publico/b/otra/catalogo"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.negocio.slug").value("otra"))
                .andExpect(jsonPath("$.servicios", hasSize(1)))
                .andExpect(jsonPath("$.servicios[0].nombre").value("Afeitado clásico"))
                .andExpect(jsonPath("$.barberos", hasSize(1)))
                .andExpect(jsonPath("$.barberos[0].nombre").value("Mateo"));
    }

    @Test
    void catalogoPublicoDeNegocioSinServiciosActivosDevuelveListasVacias() throws Exception {
        Negocio negocio = guardarNegocio("vacio", "Barbería Vacía");
        guardarServicio(negocio, "Inactivo", "10.00", 20, 1, false);
        guardarBarbero(negocio, "Inactivo Barbero", false, 1);

        mockMvc.perform(get("/api/publico/b/vacio/catalogo"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.negocio.slug").value("vacio"))
                .andExpect(jsonPath("$.negocio.agendaPublicaActiva").value(true))
                .andExpect(jsonPath("$.negocio.antelacionMinimaMin").value(60))
                .andExpect(jsonPath("$.negocio.horizonteDias").value(30))
                .andExpect(jsonPath("$.negocio.granularidadMin").value(30))
                .andExpect(jsonPath("$.negocio.horario", hasSize(0)))
                .andExpect(jsonPath("$.servicios", hasSize(0)))
                .andExpect(jsonPath("$.barberos", hasSize(0)))
                .andExpect(jsonPath("$.fidelidad.activa").value(true))
                .andExpect(jsonPath("$.fidelidad.sellosRequeridos").value(10))
                .andExpect(jsonPath("$.fidelidad.premio").value("Corte gratis"));
    }

    @Test
    void slugInexistenteDevuelve404Json() throws Exception {
        guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");

        MvcResult resultado = mockMvc.perform(get("/api/publico/b/no-existe/catalogo"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.mensaje").value("Negocio no encontrado"))
                .andReturn();
        assertEquals(404, resultado.getResponse().getStatus());
        assertTrue(ApiPruebaSoporte.cuerpo(resultado).contains("Negocio no encontrado"));
    }
}
