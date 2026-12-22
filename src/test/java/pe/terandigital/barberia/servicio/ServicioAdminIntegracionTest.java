package pe.terandigital.barberia.servicio;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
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
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte.SesionPrueba;
import pe.terandigital.barberia.soporte.BaseIntegracionTest;

import pe.terandigital.barberia.model.RolUsuario;
import pe.terandigital.barberia.model.Servicio;
@SpringBootTest
@AutoConfigureMockMvc
class ServicioAdminIntegracionTest extends BaseIntegracionTest {

    @Autowired
    private MockMvc mockMvc;

    // ------------------------------------------------------------------ CRUD

    @Test
    void crudCompletoDeServicioConAsignacionYDesasignacionDeBarberos() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocio);
        Barbero leo = guardarBarbero(negocio, "Leo", true, 1);
        Barbero dani = guardarBarbero(negocio, "Dani", true, 2);
        SesionPrueba sesion = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");

        // Crear: 201, campos normalizados y vínculos guardados.
        MvcResult creado = ApiPruebaSoporte.postConSesion(mockMvc, "/api/admin/servicios", """
                {"nombre":"  Corte clásico  ","descripcion":"  Tijera y máquina, lavado y peinado.  ",
                 "precio":25.50,"duracionMin":30,"categoria":" Cortes ","imagenUrl":"https://ejemplo.pe/corte.jpg",
                 "activo":true,"orden":1,"barberosIds":[%d,%d]}
                """.formatted(leo.getId(), dani.getId()), sesion);
        assertEquals(201, estado(creado), cuerpo(creado));
        long servicioId = ((Number) ApiPruebaSoporte.jsonCrudo(creado, "$.id")).longValue();
        assertEquals("Corte clásico", ApiPruebaSoporte.json(creado, "$.nombre"));
        assertEquals("Tijera y máquina, lavado y peinado.", ApiPruebaSoporte.json(creado, "$.descripcion"));
        assertEquals("Cortes", ApiPruebaSoporte.json(creado, "$.categoria"));
        assertEquals("https://ejemplo.pe/corte.jpg", ApiPruebaSoporte.json(creado, "$.imagenUrl"));
        assertEquals(30, ((Number) ApiPruebaSoporte.jsonCrudo(creado, "$.duracionMin")).intValue());
        assertEquals(1, ((Number) ApiPruebaSoporte.jsonCrudo(creado, "$.orden")).intValue());
        assertEquals(Boolean.TRUE, ApiPruebaSoporte.jsonCrudo(creado, "$.activo"));
        assertEquals(0, new BigDecimal("25.50")
                .compareTo(new BigDecimal(ApiPruebaSoporte.jsonCrudo(creado, "$.precio").toString())));
        List<Integer> barberosIds = ApiPruebaSoporte.jsonCrudo(creado, "$.barberosIds");
        assertEquals(List.of(leo.getId().intValue(), dani.getId().intValue()), barberosIds);
        String cuerpoCreado = cuerpo(creado);
        assertTrue(!cuerpoCreado.contains("negocioId") && !cuerpoCreado.contains("contrasena")
                && !cuerpoCreado.contains("$2"), "no debe exponer campos internos ni hashes");
        assertEquals(List.of(leo.getId(), dani.getId()), barberosDeServicioEnBd(servicioId));
        Servicio enBd = servicioRepository.findById(servicioId).orElseThrow();
        assertEquals(new BigDecimal("25.50"), enBd.getPrecio());
        assertTrue(enBd.getCreadoEn() != null && enBd.getActualizadoEn() != null);

        // Listar: 200 con el servicio y sus barberos.
        mockMvc.perform(get("/api/admin/servicios").session(sesion.sesion()))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(servicioId))
                .andExpect(jsonPath("$[0].nombre").value("Corte clásico"))
                .andExpect(jsonPath("$[0].activo").value(true))
                .andExpect(jsonPath("$[0].barberosIds", containsInAnyOrder(leo.getId().intValue(), dani.getId().intValue())));

        // Editar: cambia campos, desactiva y deja solo a Dani; descripción vacía queda null.
        MvcResult editado = ApiPruebaSoporte.putConSesion(mockMvc, "/api/admin/servicios/" + servicioId, """
                {"nombre":"Corte premium","descripcion":"","precio":30,"duracionMin":45,
                 "categoria":null,"imagenUrl":null,"activo":false,"orden":2,"barberosIds":[%d]}
                """.formatted(dani.getId()), sesion);
        assertEquals(200, estado(editado), cuerpo(editado));
        assertEquals("Corte premium", ApiPruebaSoporte.json(editado, "$.nombre"));
        assertEquals(45, ((Number) ApiPruebaSoporte.jsonCrudo(editado, "$.duracionMin")).intValue());
        assertEquals(Boolean.FALSE, ApiPruebaSoporte.jsonCrudo(editado, "$.activo"));
        assertEquals(2, ((Number) ApiPruebaSoporte.jsonCrudo(editado, "$.orden")).intValue());
        assertNull(ApiPruebaSoporte.jsonCrudo(editado, "$.descripcion"));
        assertNull(ApiPruebaSoporte.jsonCrudo(editado, "$.categoria"));
        assertNull(ApiPruebaSoporte.jsonCrudo(editado, "$.imagenUrl"));
        assertEquals(List.of(dani.getId().intValue()), ApiPruebaSoporte.jsonCrudo(editado, "$.barberosIds"));
        assertEquals(List.of(dani.getId()), barberosDeServicioEnBd(servicioId));

        // Listar incluye inactivos.
        mockMvc.perform(get("/api/admin/servicios").session(sesion.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].activo").value(false))
                .andExpect(jsonPath("$[0].barberosIds", contains(dani.getId().intValue())));

        // Sin barberosIds (null) se conservan los vínculos; con lista vacía se quitan todos.
        MvcResult sinLista = ApiPruebaSoporte.putConSesion(mockMvc, "/api/admin/servicios/" + servicioId, """
                {"nombre":"Corte premium","precio":30,"duracionMin":45,"activo":false,"orden":2}
                """, sesion);
        assertEquals(200, estado(sinLista), cuerpo(sinLista));
        assertEquals(List.of(dani.getId()), barberosDeServicioEnBd(servicioId));

        MvcResult listaVacia = ApiPruebaSoporte.putConSesion(mockMvc, "/api/admin/servicios/" + servicioId, """
                {"nombre":"Corte premium","precio":30,"duracionMin":45,"activo":false,"orden":2,"barberosIds":[]}
                """, sesion);
        assertEquals(200, estado(listaVacia), cuerpo(listaVacia));
        assertEquals(List.of(), barberosDeServicioEnBd(servicioId));
        mockMvc.perform(get("/api/admin/servicios").session(sesion.sesion()))
                .andExpect(jsonPath("$[0].barberosIds", hasSize(0)));

        // Borrar: 204, desaparece el servicio y sus vínculos.
        MvcResult borrado = ApiPruebaSoporte.deleteConSesion(mockMvc, "/api/admin/servicios/" + servicioId, sesion);
        assertEquals(204, estado(borrado));
        assertEquals(0, servicioRepository.count());
        assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM servicio_barbero", Integer.class));
        mockMvc.perform(get("/api/admin/servicios").session(sesion.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        // Borrar de nuevo: 404.
        MvcResult borradoOtraVez = ApiPruebaSoporte.deleteConSesion(
                mockMvc, "/api/admin/servicios/" + servicioId, sesion);
        assertEquals(404, estado(borradoOtraVez));
        assertEquals("Servicio no encontrado", ApiPruebaSoporte.json(borradoOtraVez, "$.mensaje"));
    }

    @Test
    void validacionesDevuelven400ConErroresPorCampo() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocio);
        SesionPrueba sesion = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");

        // Body vacío: todos los obligatorios fallan.
        MvcResult vacio = ApiPruebaSoporte.postConSesion(mockMvc, "/api/admin/servicios", "{}", sesion);
        assertEquals(400, estado(vacio));
        assertEquals("Datos inválidos", ApiPruebaSoporte.json(vacio, "$.mensaje"));
        for (String campo : List.of("nombre", "precio", "duracionMin", "activo", "orden")) {
            assertTrue(ApiPruebaSoporte.jsonCrudo(vacio, "$.errores." + campo) != null,
                    "debe reportar error en " + campo);
        }

        // Nombre en blanco, precio negativo, duración 4, orden negativo y activo null.
        MvcResult invalido = ApiPruebaSoporte.postConSesion(mockMvc, "/api/admin/servicios", """
                {"nombre":"   ","precio":-0.01,"duracionMin":4,"activo":null,"orden":-1}
                """, sesion);
        assertEquals(400, estado(invalido));
        assertTrue(ApiPruebaSoporte.jsonCrudo(invalido, "$.errores.nombre") != null);
        assertTrue(ApiPruebaSoporte.jsonCrudo(invalido, "$.errores.precio") != null);
        assertTrue(ApiPruebaSoporte.jsonCrudo(invalido, "$.errores.duracionMin") != null);
        assertTrue(ApiPruebaSoporte.jsonCrudo(invalido, "$.errores.activo") != null);
        assertTrue(ApiPruebaSoporte.jsonCrudo(invalido, "$.errores.orden") != null);

        // Duración 241 y precio con 3 decimales.
        MvcResult limites = ApiPruebaSoporte.postConSesion(mockMvc, "/api/admin/servicios", """
                {"nombre":"Corte","precio":10.999,"duracionMin":241,"activo":true,"orden":1}
                """, sesion);
        assertEquals(400, estado(limites));
        assertTrue(ApiPruebaSoporte.jsonCrudo(limites, "$.errores.precio") != null);
        assertTrue(ApiPruebaSoporte.jsonCrudo(limites, "$.errores.duracionMin") != null);

        // Longitudes máximas: nombre 121 y descripción 501.
        String nombreLargo = "a".repeat(121);
        String descripcionLarga = "b".repeat(501);
        MvcResult largos = ApiPruebaSoporte.postConSesion(mockMvc, "/api/admin/servicios", """
                {"nombre":"%s","descripcion":"%s","precio":10,"duracionMin":30,"activo":true,"orden":1}
                """.formatted(nombreLargo, descripcionLarga), sesion);
        assertEquals(400, estado(largos));
        assertTrue(ApiPruebaSoporte.jsonCrudo(largos, "$.errores.nombre") != null);
        assertTrue(ApiPruebaSoporte.jsonCrudo(largos, "$.errores.descripcion") != null);

        // Límites válidos: precio 0, duración 5 y 240 se aceptan.
        MvcResult precioCero = ApiPruebaSoporte.postConSesion(mockMvc, "/api/admin/servicios", """
                {"nombre":"Degradado","descripcion":"","precio":0,"duracionMin":5,"activo":true,"orden":0}
                """, sesion);
        assertEquals(201, estado(precioCero), cuerpo(precioCero));
        long id = ((Number) ApiPruebaSoporte.jsonCrudo(precioCero, "$.id")).longValue();
        MvcResult duracionMax = ApiPruebaSoporte.putConSesion(mockMvc, "/api/admin/servicios/" + id, """
                {"nombre":"Degradado","precio":0,"duracionMin":240,"activo":true,"orden":0}
                """, sesion);
        assertEquals(200, estado(duracionMax), cuerpo(duracionMax));

        // JSON ilegible y path inválido.
        MvcResult malJson = ApiPruebaSoporte.postConSesion(mockMvc, "/api/admin/servicios", "{esto no es json", sesion);
        assertEquals(400, estado(malJson));
        assertEquals("Solicitud inválida", ApiPruebaSoporte.json(malJson, "$.mensaje"));

        MvcResult pathInvalido = ApiPruebaSoporte.putConSesion(mockMvc, "/api/admin/servicios/abc", """
                {"nombre":"Corte","precio":10,"duracionMin":30,"activo":true,"orden":1}
                """, sesion);
        assertEquals(400, estado(pathInvalido));
        assertEquals("Solicitud inválida", ApiPruebaSoporte.json(pathInvalido, "$.mensaje"));

        // Actualizar uno inexistente: 404.
        MvcResult noExiste = ApiPruebaSoporte.putConSesion(mockMvc, "/api/admin/servicios/999999", """
                {"nombre":"Corte","precio":10,"duracionMin":30,"activo":true,"orden":1}
                """, sesion);
        assertEquals(404, estado(noExiste));
        assertEquals("Servicio no encontrado", ApiPruebaSoporte.json(noExiste, "$.mensaje"));

        assertEquals(1, servicioRepository.count(), "solo el servicio válido debe quedar");
    }

    @Test
    void nombreDuplicadoEnElMismoNegocioDevuelve409YPermitidoEnOtro() throws Exception {
        Negocio negocioA = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocioA);
        Negocio negocioB = guardarNegocio("otra", "Otra Barbería");
        guardarAdmin(negocioB, "admin@otra.pe", "OtraClave2026!", "Admin B", pe.terandigital.barberia.model.RolUsuario.DUENO, true);

        SesionPrueba sesionA = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");
        SesionPrueba sesionB = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@otra.pe", "OtraClave2026!");

        MvcResult primero = ApiPruebaSoporte.postConSesion(mockMvc, "/api/admin/servicios", """
                {"nombre":"Corte clásico","precio":25,"duracionMin":30,"activo":true,"orden":1}
                """, sesionA);
        assertEquals(201, estado(primero), cuerpo(primero));

        // Mismo nombre (con mayúsculas/espacios distintos) en el mismo negocio: 409.
        MvcResult duplicado = ApiPruebaSoporte.postConSesion(mockMvc, "/api/admin/servicios", """
                {"nombre":"  corte CLÁSICO ","precio":30,"duracionMin":40,"activo":true,"orden":2}
                """, sesionA);
        assertEquals(409, estado(duplicado));
        assertEquals("Ya existe un servicio con ese nombre en el negocio",
                ApiPruebaSoporte.json(duplicado, "$.mensaje"));
        assertEquals(1, servicioRepository.count());

        // Editar otro servicio para dejarlo con el mismo nombre: también 409.
        MvcResult segundo = ApiPruebaSoporte.postConSesion(mockMvc, "/api/admin/servicios", """
                {"nombre":"Corte fade","precio":30,"duracionMin":40,"activo":true,"orden":2}
                """, sesionA);
        assertEquals(201, estado(segundo), cuerpo(segundo));
        long segundoId = ((Number) ApiPruebaSoporte.jsonCrudo(segundo, "$.id")).longValue();
        MvcResult choque = ApiPruebaSoporte.putConSesion(mockMvc, "/api/admin/servicios/" + segundoId, """
                {"nombre":"Corte clásico","precio":30,"duracionMin":40,"activo":true,"orden":2}
                """, sesionA);
        assertEquals(409, estado(choque));
        assertEquals("Ya existe un servicio con ese nombre en el negocio", ApiPruebaSoporte.json(choque, "$.mensaje"));
        assertEquals("Corte fade", servicioRepository.findById(segundoId).orElseThrow().getNombre());

        // Guardar el mismo servicio conservando su nombre: 200.
        MvcResult mismo = ApiPruebaSoporte.putConSesion(mockMvc, "/api/admin/servicios/" + segundoId, """
                {"nombre":"Corte fade","precio":35,"duracionMin":40,"activo":true,"orden":2}
                """, sesionA);
        assertEquals(200, estado(mismo), cuerpo(mismo));
        assertEquals(0, new BigDecimal("35.00")
                .compareTo(servicioRepository.findById(segundoId).orElseThrow().getPrecio()));

        // Mismo nombre en otro negocio: permitido.
        MvcResult enOtro = ApiPruebaSoporte.postConSesion(mockMvc, "/api/admin/servicios", """
                {"nombre":"Corte clásico","precio":25,"duracionMin":30,"activo":true,"orden":1}
                """, sesionB);
        assertEquals(201, estado(enOtro), cuerpo(enOtro));
        assertEquals(3, servicioRepository.count());
    }

    @Test
    void barberoDeOtroNegocioOInexistenteEsRechazado() throws Exception {
        Negocio negocioA = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocioA);
        Barbero leo = guardarBarbero(negocioA, "Leo", true, 1);
        Negocio negocioB = guardarNegocio("otra", "Otra Barbería");
        Barbero santi = guardarBarbero(negocioB, "Santi", true, 1);

        SesionPrueba sesionA = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");

        // Crear con barbero de otro negocio: 400 y no se crea nada.
        MvcResult conAjeno = ApiPruebaSoporte.postConSesion(mockMvc, "/api/admin/servicios", """
                {"nombre":"Corte clásico","precio":25,"duracionMin":30,"activo":true,"orden":1,"barberosIds":[%d]}
                """.formatted(santi.getId()), sesionA);
        assertEquals(400, estado(conAjeno));
        assertEquals("Uno o más barberos no existen en este negocio",
                ApiPruebaSoporte.json(conAjeno, "$.mensaje"));
        assertEquals(0, servicioRepository.count());

        // Crear con id inexistente: 400.
        MvcResult inexistente = ApiPruebaSoporte.postConSesion(mockMvc, "/api/admin/servicios", """
                {"nombre":"Corte clásico","precio":25,"duracionMin":30,"activo":true,"orden":1,"barberosIds":[999999]}
                """, sesionA);
        assertEquals(400, estado(inexistente));
        assertEquals(0, servicioRepository.count());

        // Crear con barbero propio: 201.
        MvcResult valido = ApiPruebaSoporte.postConSesion(mockMvc, "/api/admin/servicios", """
                {"nombre":"Corte clásico","precio":25,"duracionMin":30,"activo":true,"orden":1,"barberosIds":[%d]}
                """.formatted(leo.getId()), sesionA);
        assertEquals(201, estado(valido), cuerpo(valido));
        long servicioId = ((Number) ApiPruebaSoporte.jsonCrudo(valido, "$.id")).longValue();
        assertEquals(List.of(leo.getId()), barberosDeServicioEnBd(servicioId));

        // Editar intentando asignar un barbero de otro negocio: 400 y los vínculos no cambian.
        MvcResult editarAjeno = ApiPruebaSoporte.putConSesion(mockMvc, "/api/admin/servicios/" + servicioId, """
                {"nombre":"Corte clásico","precio":25,"duracionMin":30,"activo":true,"orden":1,"barberosIds":[%d,%d]}
                """.formatted(leo.getId(), santi.getId()), sesionA);
        assertEquals(400, estado(editarAjeno));
        assertEquals(List.of(leo.getId()), barberosDeServicioEnBd(servicioId));

        // Un id null dentro de la lista también es inválido.
        MvcResult conNull = ApiPruebaSoporte.postConSesion(mockMvc, "/api/admin/servicios", """
                {"nombre":"Otro","precio":25,"duracionMin":30,"activo":true,"orden":2,"barberosIds":[null]}
                """, sesionA);
        assertEquals(400, estado(conNull));
        assertTrue(cuerpo(conNull).contains("Barbero inválido"),
                "el id null dentro de la lista debe reportarse: " + cuerpo(conNull));
    }

    @Test
    void listadoOrdenaPorOrdenLuegoNombreEIncluyeInactivos() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocio);
        guardarServicio(negocio, "Zeta", "20.00", 30, 2, true);
        guardarServicio(negocio, "Alfa", "20.00", 30, 2, true);
        guardarServicio(negocio, "Beta", "20.00", 30, 1, false);
        guardarServicio(negocio, "Corte", "20.00", 30, 3, true);

        SesionPrueba sesion = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");

        mockMvc.perform(get("/api/admin/servicios").session(sesion.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(4)))
                .andExpect(jsonPath("$[*].nombre", contains("Beta", "Alfa", "Zeta", "Corte")))
                .andExpect(jsonPath("$[0].activo").value(false))
                .andExpect(jsonPath("$[1].activo").value(true))
                .andExpect(jsonPath("$[2].activo").value(true))
                .andExpect(jsonPath("$[3].activo").value(true));
    }

    @Test
    void unAdminNoVeNiTocaServiciosDeOtroNegocio() throws Exception {
        Negocio negocioA = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocioA);
        Servicio servicioA = guardarServicio(negocioA, "Corte clásico", "25.00", 30, 1, true);

        Negocio negocioB = guardarNegocio("otra", "Otra Barbería");
        guardarAdmin(negocioB, "admin@otra.pe", "OtraClave2026!", "Admin B",
                pe.terandigital.barberia.model.RolUsuario.DUENO, true);
        Servicio servicioB = guardarServicio(negocioB, "Corte fade", "30.00", 40, 1, true);

        SesionPrueba sesionB = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@otra.pe", "OtraClave2026!");

        mockMvc.perform(get("/api/admin/servicios").session(sesionB.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(servicioB.getId()))
                .andExpect(jsonPath("$[0].nombre").value("Corte fade"));

        MvcResult editarAjeno = ApiPruebaSoporte.putConSesion(mockMvc, "/api/admin/servicios/" + servicioA.getId(), """
                {"nombre":"Hackeado","precio":1,"duracionMin":30,"activo":true,"orden":1}
                """, sesionB);
        assertEquals(404, estado(editarAjeno));
        assertEquals("Servicio no encontrado", ApiPruebaSoporte.json(editarAjeno, "$.mensaje"));

        MvcResult borrarAjeno = ApiPruebaSoporte.deleteConSesion(
                mockMvc, "/api/admin/servicios/" + servicioA.getId(), sesionB);
        assertEquals(404, estado(borrarAjeno));
        assertEquals("Servicio no encontrado", ApiPruebaSoporte.json(borrarAjeno, "$.mensaje"));

        // El servicio de A sigue intacto.
        Servicio enBd = servicioRepository.findById(servicioA.getId()).orElseThrow();
        assertEquals("Corte clásico", enBd.getNombre());
        assertEquals(2, servicioRepository.count());
    }

    @Test
    void sinSesionOSinCsrfNoSePuedeModificar() throws Exception {
        mockMvc.perform(get("/api/admin/servicios"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.mensaje").value("No autenticado"));

        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocio);
        SesionPrueba sesion = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");

        MvcResult sinCsrf = mockMvc.perform(post("/api/admin/servicios")
                        .session(sesion.sesion())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nombre":"Corte clásico","precio":25,"duracionMin":30,"activo":true,"orden":1}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.mensaje").value("Token CSRF inválido o ausente"))
                .andReturn();
        assertEquals(403, estado(sinCsrf));
        assertEquals(0, servicioRepository.count());
    }

    private static int estado(MvcResult resultado) {
        return resultado.getResponse().getStatus();
    }

    private static String cuerpo(MvcResult resultado) throws Exception {
        return ApiPruebaSoporte.cuerpo(resultado);
    }
}
