package pe.terandigital.barberia.barbero;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.model.Servicio;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte;
import pe.terandigital.barberia.soporte.ApiPruebaSoporte.SesionPrueba;
import pe.terandigital.barberia.soporte.BaseIntegracionTest;
import pe.terandigital.barberia.model.RolUsuario;
import pe.terandigital.barberia.model.Usuario;

import pe.terandigital.barberia.model.Barbero;
@SpringBootTest
@AutoConfigureMockMvc
class BarberoAdminIntegracionTest extends BaseIntegracionTest {

    @Autowired
    private MockMvc mockMvc;

    // ------------------------------------------------------------------ CRUD

    @Test
    void crudDeBarberosConAsignacionYDesasignacionDeServicios() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocio);
        Servicio clasico = guardarServicio(negocio, "Corte clásico", "25.00", 30, 1, true);
        Servicio fade = guardarServicio(negocio, "Corte fade", "30.00", 40, 2, true);
        Servicio nino = guardarServicio(negocio, "Corte niño", "20.00", 30, 3, true);
        SesionPrueba sesion = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");

        // Crear: 201, sin acceso, con servicios asignados.
        MvcResult creado = ApiPruebaSoporte.postConSesion(mockMvc, "/api/admin/barberos", """
                {"nombre":"  Leo  ","fotoUrl":"https://ejemplo.pe/leo.jpg","activo":true,"orden":1,"serviciosIds":[%d,%d]}
                """.formatted(clasico.getId(), fade.getId()), sesion);
        assertEquals(201, estado(creado), cuerpo(creado));
        long leoId = ((Number) ApiPruebaSoporte.jsonCrudo(creado, "$.id")).longValue();
        assertEquals("Leo", ApiPruebaSoporte.json(creado, "$.nombre"));
        assertEquals("https://ejemplo.pe/leo.jpg", ApiPruebaSoporte.json(creado, "$.fotoUrl"));
        assertEquals(Boolean.TRUE, ApiPruebaSoporte.jsonCrudo(creado, "$.activo"));
        assertEquals(1, ((Number) ApiPruebaSoporte.jsonCrudo(creado, "$.orden")).intValue());
        assertEquals(List.of(clasico.getId().intValue(), fade.getId().intValue()),
                ApiPruebaSoporte.jsonCrudo(creado, "$.serviciosIds"));
        assertNull(ApiPruebaSoporte.jsonCrudo(creado, "$.acceso"));
        String cuerpoCreado = cuerpo(creado);
        assertFalse(cuerpoCreado.contains("negocioId") || cuerpoCreado.contains("contrasena")
                || cuerpoCreado.contains("$2"), "no debe exponer campos internos ni hashes");
        assertEquals(List.of(clasico.getId(), fade.getId()), serviciosDeBarberoEnBd(leoId));

        // Listar.
        mockMvc.perform(get("/api/admin/barberos").session(sesion.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(leoId))
                .andExpect(jsonPath("$[0].nombre").value("Leo"))
                .andExpect(jsonPath("$[0].activo").value(true))
                .andExpect(jsonPath("$[0].serviciosIds", contains(clasico.getId().intValue(), fade.getId().intValue())))
                .andExpect(jsonPath("$[0].acceso").value(nullValue()));

        // Editar: cambia nombre/orden/activo/foto y reemplaza servicios por fade + niño.
        MvcResult editado = ApiPruebaSoporte.putConSesion(mockMvc, "/api/admin/barberos/" + leoId, """
                {"nombre":"Leo Actualizado","fotoUrl":"","activo":false,"orden":4,"serviciosIds":[%d,%d]}
                """.formatted(fade.getId(), nino.getId()), sesion);
        assertEquals(200, estado(editado), cuerpo(editado));
        assertEquals("Leo Actualizado", ApiPruebaSoporte.json(editado, "$.nombre"));
        assertNull(ApiPruebaSoporte.jsonCrudo(editado, "$.fotoUrl"));
        assertEquals(Boolean.FALSE, ApiPruebaSoporte.jsonCrudo(editado, "$.activo"));
        assertEquals(4, ((Number) ApiPruebaSoporte.jsonCrudo(editado, "$.orden")).intValue());
        assertEquals(List.of(fade.getId().intValue(), nino.getId().intValue()),
                ApiPruebaSoporte.jsonCrudo(editado, "$.serviciosIds"));
        assertEquals(List.of(fade.getId(), nino.getId()), serviciosDeBarberoEnBd(leoId));

        // El listado de servicios refleja los vínculos.
        mockMvc.perform(get("/api/admin/servicios").session(sesion.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].nombre").value("Corte clásico"))
                .andExpect(jsonPath("$[0].barberosIds", hasSize(0)))
                .andExpect(jsonPath("$[1].nombre").value("Corte fade"))
                .andExpect(jsonPath("$[1].barberosIds", contains((int) leoId)))
                .andExpect(jsonPath("$[2].nombre").value("Corte niño"))
                .andExpect(jsonPath("$[2].barberosIds", contains((int) leoId)));

        // serviciosIds null conserva los vínculos; lista vacía los quita.
        MvcResult sinLista = ApiPruebaSoporte.putConSesion(mockMvc, "/api/admin/barberos/" + leoId, """
                {"nombre":"Leo Actualizado","activo":false,"orden":4}
                """, sesion);
        assertEquals(200, estado(sinLista), cuerpo(sinLista));
        assertEquals(List.of(fade.getId(), nino.getId()), serviciosDeBarberoEnBd(leoId));

        MvcResult listaVacia = ApiPruebaSoporte.putConSesion(mockMvc, "/api/admin/barberos/" + leoId, """
                {"nombre":"Leo Actualizado","activo":false,"orden":4,"serviciosIds":[]}
                """, sesion);
        assertEquals(200, estado(listaVacia), cuerpo(listaVacia));
        assertEquals(List.of(), serviciosDeBarberoEnBd(leoId));

        // Borrar sin acceso: 204 y desaparecen vínculos.
        asignarDirecto(clasico.getId(), leoId);
        MvcResult borrado = ApiPruebaSoporte.deleteConSesion(mockMvc, "/api/admin/barberos/" + leoId, sesion);
        assertEquals(204, estado(borrado));
        assertEquals(0, barberoRepository.count());
        assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM servicio_barbero", Integer.class));
        mockMvc.perform(get("/api/admin/barberos").session(sesion.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        MvcResult borrarOtraVez = ApiPruebaSoporte.deleteConSesion(mockMvc, "/api/admin/barberos/" + leoId, sesion);
        assertEquals(404, estado(borrarOtraVez));
        assertEquals("Barbero no encontrado", ApiPruebaSoporte.json(borrarOtraVez, "$.mensaje"));
    }

    @Test
    void validacionesDeBarberoYNombreDuplicado() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocio);
        Servicio propio = guardarServicio(negocio, "Corte clásico", "25.00", 30, 1, true);
        Negocio otro = guardarNegocio("otra", "Otra Barbería");
        Servicio ajeno = guardarServicio(otro, "Corte fade", "30.00", 40, 1, true);
        SesionPrueba sesion = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");

        MvcResult vacio = ApiPruebaSoporte.postConSesion(mockMvc, "/api/admin/barberos", "{}", sesion);
        assertEquals(400, estado(vacio));
        assertEquals("Datos inválidos", ApiPruebaSoporte.json(vacio, "$.mensaje"));
        for (String campo : List.of("nombre", "activo", "orden")) {
            assertTrue(ApiPruebaSoporte.jsonCrudo(vacio, "$.errores." + campo) != null,
                    "debe reportar error en " + campo);
        }

        MvcResult nombreBlanco = ApiPruebaSoporte.postConSesion(mockMvc, "/api/admin/barberos", """
                {"nombre":"   ","activo":true,"orden":1}
                """, sesion);
        assertEquals(400, estado(nombreBlanco));
        assertTrue(ApiPruebaSoporte.jsonCrudo(nombreBlanco, "$.errores.nombre") != null);

        MvcResult ordenNegativo = ApiPruebaSoporte.postConSesion(mockMvc, "/api/admin/barberos", """
                {"nombre":"Leo","activo":true,"orden":-1}
                """, sesion);
        assertEquals(400, estado(ordenNegativo));
        assertTrue(ApiPruebaSoporte.jsonCrudo(ordenNegativo, "$.errores.orden") != null);

        // Servicio de otro negocio o inexistente: 400 y no se crea el barbero.
        MvcResult servicioAjeno = ApiPruebaSoporte.postConSesion(mockMvc, "/api/admin/barberos", """
                {"nombre":"Leo","activo":true,"orden":1,"serviciosIds":[%d]}
                """.formatted(ajeno.getId()), sesion);
        assertEquals(400, estado(servicioAjeno));
        assertEquals("Uno o más servicios no existen en este negocio",
                ApiPruebaSoporte.json(servicioAjeno, "$.mensaje"));
        assertEquals(0, barberoRepository.count());

        MvcResult servicioInexistente = ApiPruebaSoporte.postConSesion(mockMvc, "/api/admin/barberos", """
                {"nombre":"Leo","activo":true,"orden":1,"serviciosIds":[999999]}
                """, sesion);
        assertEquals(400, estado(servicioInexistente));
        assertEquals(0, barberoRepository.count());

        // Crear válido y duplicar nombre en el mismo negocio: 409.
        MvcResult leo = ApiPruebaSoporte.postConSesion(mockMvc, "/api/admin/barberos", """
                {"nombre":"Leo","activo":true,"orden":1,"serviciosIds":[%d]}
                """.formatted(propio.getId()), sesion);
        assertEquals(201, estado(leo), cuerpo(leo));
        long leoId = ((Number) ApiPruebaSoporte.jsonCrudo(leo, "$.id")).longValue();

        MvcResult duplicado = ApiPruebaSoporte.postConSesion(mockMvc, "/api/admin/barberos", """
                {"nombre":"  leo ","activo":true,"orden":2}
                """, sesion);
        assertEquals(409, estado(duplicado));
        assertEquals("Ya existe un barbero con ese nombre en el negocio",
                ApiPruebaSoporte.json(duplicado, "$.mensaje"));
        assertEquals(1, barberoRepository.count());

        // Editar con id inexistente: 404.
        MvcResult noExiste = ApiPruebaSoporte.putConSesion(mockMvc, "/api/admin/barberos/999999", """
                {"nombre":"Nadie","activo":true,"orden":1}
                """, sesion);
        assertEquals(404, estado(noExiste));
        assertEquals("Barbero no encontrado", ApiPruebaSoporte.json(noExiste, "$.mensaje"));
        assertNotNull(barberoRepository.findById(leoId).orElse(null));
    }

    @Test
    void unAdminNoVeNiTocaBarberosDeOtroNegocio() throws Exception {
        Negocio negocioA = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocioA);
        Barbero leo = guardarBarbero(negocioA, "Leo");

        Negocio negocioB = guardarNegocio("otra", "Otra Barbería");
        guardarAdmin(negocioB, "admin@otra.pe", "OtraClave2026!", "Admin B", RolUsuario.DUENO, true);
        Barbero santi = guardarBarbero(negocioB, "Santi");
        SesionPrueba sesionB = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@otra.pe", "OtraClave2026!");
        SesionPrueba sesionA = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");

        mockMvc.perform(get("/api/admin/barberos").session(sesionB.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(santi.getId()))
                .andExpect(jsonPath("$[0].nombre").value("Santi"));

        mockMvc.perform(get("/api/admin/barberos").session(sesionA.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(leo.getId()));

        MvcResult editarAjeno = ApiPruebaSoporte.putConSesion(mockMvc, "/api/admin/barberos/" + leo.getId(), """
                {"nombre":"Hackeado","activo":false,"orden":9}
                """, sesionB);
        assertEquals(404, estado(editarAjeno));
        assertEquals("Barbero no encontrado", ApiPruebaSoporte.json(editarAjeno, "$.mensaje"));

        MvcResult borrarAjeno = ApiPruebaSoporte.deleteConSesion(
                mockMvc, "/api/admin/barberos/" + leo.getId(), sesionB);
        assertEquals(404, estado(borrarAjeno));

        MvcResult accesoAjeno = ApiPruebaSoporte.putConSesion(
                mockMvc, "/api/admin/barberos/" + leo.getId() + "/acceso", """
                        {"correo":"intruso@otra.pe","contrasena":"Intruso2026!"}
                        """, sesionB);
        assertEquals(404, estado(accesoAjeno));
        assertEquals("Barbero no encontrado", ApiPruebaSoporte.json(accesoAjeno, "$.mensaje"));
        assertEquals(2, usuarioRepository.count(), "solo los admins de A y B; no se creó acceso para Leo");
        assertTrue(usuarioRepository.findByBarberoId(leo.getId()).isEmpty());
        assertEquals("Leo", barberoRepository.findById(leo.getId()).orElseThrow().getNombre());
    }

    // ---------------------------------------------------------------- Acceso

    @Test
    void crearAccesoPermiteLoginDeBarberoYActualizarCambiaCorreoYContrasena() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocio);
        Barbero leo = guardarBarbero(negocio, "Leo", true, 1);
        SesionPrueba sesionAdmin = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");

        // Crear acceso: correo normalizado, contraseña nunca en la respuesta.
        MvcResult creado = ApiPruebaSoporte.putConSesion(
                mockMvc, "/api/admin/barberos/" + leo.getId() + "/acceso", """
                        {"correo":"  Leo@Brooklyn.PE  ","contrasena":"Barbero2026!"}
                        """, sesionAdmin);
        assertEquals(200, estado(creado), cuerpo(creado));
        assertEquals("{\"correo\":\"leo@brooklyn.pe\"}", cuerpo(creado));
        assertFalse(cuerpo(creado).contains("contrasena") || cuerpo(creado).contains("$2"));

        Usuario acceso = usuarioRepository.findByBarberoId(leo.getId()).orElseThrow();
        assertEquals("leo@brooklyn.pe", acceso.getCorreo());
        assertEquals(RolUsuario.BARBERO, acceso.getRol());
        assertTrue(acceso.isActivo());
        assertEquals(negocio.getId(), acceso.getNegocio().getId());
        assertEquals(leo.getId(), acceso.getBarbero().getId());
        assertEquals("Leo", acceso.getNombre());
        assertTrue(acceso.getContrasenaHash().matches("^\\$2[aby]\\$12\\$.{53}$"),
                "el hash debe ser BCrypt fuerza 12");
        assertTrue(passwordEncoder.matches("Barbero2026!", acceso.getContrasenaHash()));
        long usuarioId = acceso.getId();

        // Listado muestra acceso con correo (nunca hash).
        mockMvc.perform(get("/api/admin/barberos").session(sesionAdmin.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].acceso.correo").value("leo@brooklyn.pe"))
                .andExpect(jsonPath("$[0].acceso.contrasenaHash").doesNotExist())
                .andExpect(jsonPath("$[0].acceso.contrasena").doesNotExist());

        // Login del barbero: rol BARBERO + barberoId/barberoNombre + negocio.
        MvcResult login = ApiPruebaSoporte.login(mockMvc, "leo@brooklyn.pe", "Barbero2026!",
                ApiPruebaSoporte.obtenerCsrf(mockMvc));
        assertEquals(200, estado(login), cuerpo(login));
        assertEquals("leo@brooklyn.pe", ApiPruebaSoporte.json(login, "$.usuario.correo"));
        assertEquals("Leo", ApiPruebaSoporte.json(login, "$.usuario.nombre"));
        assertEquals("BARBERO", ApiPruebaSoporte.json(login, "$.usuario.rol"));
        assertEquals(leo.getId().intValue(), ((Number) ApiPruebaSoporte.jsonCrudo(login, "$.usuario.barberoId")).intValue());
        assertEquals("Leo", ApiPruebaSoporte.json(login, "$.usuario.barberoNombre"));
        assertEquals("brooklyn", ApiPruebaSoporte.json(login, "$.negocio.slug"));
        assertFalse(cuerpo(login).contains("contrasena") || cuerpo(login).contains("$2"));

        // Actualizar acceso: cambia correo y contraseña, conserva el mismo usuario y barbero_id.
        MvcResult actualizado = ApiPruebaSoporte.putConSesion(
                mockMvc, "/api/admin/barberos/" + leo.getId() + "/acceso", """
                        {"correo":"leonardo@brooklyn.pe","contrasena":"NuevaClave2026!"}
                        """, sesionAdmin);
        assertEquals(200, estado(actualizado), cuerpo(actualizado));
        assertEquals("{\"correo\":\"leonardo@brooklyn.pe\"}", cuerpo(actualizado));
        assertEquals(2, usuarioRepository.count(), "admin + Leo, sin duplicar el usuario del barbero");
        Usuario actualizadoBd = usuarioRepository.findByBarberoId(leo.getId()).orElseThrow();
        assertEquals(usuarioId, actualizadoBd.getId());
        assertEquals("leonardo@brooklyn.pe", actualizadoBd.getCorreo());
        assertTrue(passwordEncoder.matches("NuevaClave2026!", actualizadoBd.getContrasenaHash()));

        // Credenciales viejas ya no sirven; las nuevas sí.
        assertEquals(401, estado(ApiPruebaSoporte.login(mockMvc, "leo@brooklyn.pe", "Barbero2026!",
                ApiPruebaSoporte.obtenerCsrf(mockMvc))));
        assertEquals(401, estado(ApiPruebaSoporte.login(mockMvc, "leonardo@brooklyn.pe", "Barbero2026!",
                ApiPruebaSoporte.obtenerCsrf(mockMvc))));
        MvcResult loginNuevo = ApiPruebaSoporte.login(mockMvc, "leonardo@brooklyn.pe", "NuevaClave2026!",
                ApiPruebaSoporte.obtenerCsrf(mockMvc));
        assertEquals(200, estado(loginNuevo), cuerpo(loginNuevo));
        assertEquals("BARBERO", ApiPruebaSoporte.json(loginNuevo, "$.usuario.rol"));
        assertEquals(leo.getId().intValue(),
                ((Number) ApiPruebaSoporte.jsonCrudo(loginNuevo, "$.usuario.barberoId")).intValue());

        // El admin sigue entrando normalmente.
        MvcResult loginAdmin = ApiPruebaSoporte.login(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!",
                ApiPruebaSoporte.obtenerCsrf(mockMvc));
        assertEquals(200, estado(loginAdmin));
        assertEquals("DUENO", ApiPruebaSoporte.json(loginAdmin, "$.usuario.rol"));
    }

    @Test
    void accesoDeBarberoInactivoOUsuarioInactivoNoPermiteLoginPeroSeReactivaConNuevaClave() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocio);
        Barbero leo = guardarBarbero(negocio, "Leo", true, 1);
        SesionPrueba sesionAdmin = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");

        MvcResult creado = ApiPruebaSoporte.putConSesion(
                mockMvc, "/api/admin/barberos/" + leo.getId() + "/acceso", """
                        {"correo":"leo@brooklyn.pe","contrasena":"Barbero2026!"}
                        """, sesionAdmin);
        assertEquals(200, estado(creado));
        assertEquals(200, estado(ApiPruebaSoporte.login(mockMvc, "leo@brooklyn.pe", "Barbero2026!",
                ApiPruebaSoporte.obtenerCsrf(mockMvc))));

        // Barbero inactivo: login 401 genérico.
        Barbero inactivo = barberoRepository.findById(leo.getId()).orElseThrow();
        inactivo.setActivo(false);
        barberoRepository.saveAndFlush(inactivo);
        MvcResult loginBarberoInactivo = ApiPruebaSoporte.login(mockMvc, "leo@brooklyn.pe", "Barbero2026!",
                ApiPruebaSoporte.obtenerCsrf(mockMvc));
        assertEquals(401, estado(loginBarberoInactivo));
        assertEquals("{\"mensaje\":\"Credenciales inválidas\"}", cuerpo(loginBarberoInactivo));

        // Reactivar barbero; el admin no se ve afectado.
        inactivo.setActivo(true);
        barberoRepository.saveAndFlush(inactivo);
        assertEquals(200, estado(ApiPruebaSoporte.login(mockMvc, "leo@brooklyn.pe", "Barbero2026!",
                ApiPruebaSoporte.obtenerCsrf(mockMvc))));
        assertEquals(200, estado(ApiPruebaSoporte.login(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!",
                ApiPruebaSoporte.obtenerCsrf(mockMvc))));

        // Usuario inactivo: login 401 genérico.
        Usuario acceso = usuarioRepository.findByBarberoId(leo.getId()).orElseThrow();
        acceso.setActivo(false);
        usuarioRepository.saveAndFlush(acceso);
        MvcResult loginUsuarioInactivo = ApiPruebaSoporte.login(mockMvc, "leo@brooklyn.pe", "Barbero2026!",
                ApiPruebaSoporte.obtenerCsrf(mockMvc));
        assertEquals(401, estado(loginUsuarioInactivo));
        assertEquals("{\"mensaje\":\"Credenciales inválidas\"}", cuerpo(loginUsuarioInactivo));

        // Guardar acceso de nuevo reactiva al usuario y cambia la contraseña.
        MvcResult reactivado = ApiPruebaSoporte.putConSesion(
                mockMvc, "/api/admin/barberos/" + leo.getId() + "/acceso", """
                        {"correo":"leo@brooklyn.pe","contrasena":"OtraClave2026!"}
                        """, sesionAdmin);
        assertEquals(200, estado(reactivado), cuerpo(reactivado));
        assertTrue(usuarioRepository.findByBarberoId(leo.getId()).orElseThrow().isActivo());
        assertEquals(200, estado(ApiPruebaSoporte.login(mockMvc, "leo@brooklyn.pe", "OtraClave2026!",
                ApiPruebaSoporte.obtenerCsrf(mockMvc))));
        assertEquals(401, estado(ApiPruebaSoporte.login(mockMvc, "leo@brooklyn.pe", "Barbero2026!",
                ApiPruebaSoporte.obtenerCsrf(mockMvc))));
    }

    @Test
    void accesoRechazaCorreoDuplicadoContrasenaCortaYCorreoInvalido() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        Usuario admin = guardarAdminDemo(negocio);
        String hashAdmin = admin.getContrasenaHash();
        Barbero leo = guardarBarbero(negocio, "Leo", true, 1);
        Barbero dani = guardarBarbero(negocio, "Dani", true, 2);
        SesionPrueba sesionAdmin = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");

        // Correo del admin (mismo negocio): 409 y el admin intacto.
        MvcResult conCorreoAdmin = ApiPruebaSoporte.putConSesion(
                mockMvc, "/api/admin/barberos/" + leo.getId() + "/acceso", """
                        {"correo":"admin@brooklyn.pe","contrasena":"Barbero2026!"}
                        """, sesionAdmin);
        assertEquals(409, estado(conCorreoAdmin));
        assertEquals("Ya existe un usuario con ese correo en este negocio",
                ApiPruebaSoporte.json(conCorreoAdmin, "$.mensaje"));
        assertEquals(1, usuarioRepository.count());
        Usuario adminBd = usuarioRepository.findById(admin.getId()).orElseThrow();
        assertEquals(RolUsuario.DUENO, adminBd.getRol());
        assertEquals(hashAdmin, adminBd.getContrasenaHash());
        assertNull(adminBd.getBarbero());

        // Contraseña corta (9 caracteres), vacía o demasiado larga: 400.
        MvcResult claveCorta = ApiPruebaSoporte.putConSesion(
                mockMvc, "/api/admin/barberos/" + leo.getId() + "/acceso", """
                        {"correo":"leo@brooklyn.pe","contrasena":"corta1234"}
                        """, sesionAdmin);
        assertEquals(400, estado(claveCorta));
        assertEquals("Datos inválidos", ApiPruebaSoporte.json(claveCorta, "$.mensaje"));
        assertTrue(ApiPruebaSoporte.jsonCrudo(claveCorta, "$.errores.contrasena") != null);

        MvcResult claveVacia = ApiPruebaSoporte.putConSesion(
                mockMvc, "/api/admin/barberos/" + leo.getId() + "/acceso", """
                        {"correo":"leo@brooklyn.pe","contrasena":""}
                        """, sesionAdmin);
        assertEquals(400, estado(claveVacia));
        assertTrue(ApiPruebaSoporte.jsonCrudo(claveVacia, "$.errores.contrasena") != null);

        MvcResult claveLarga = ApiPruebaSoporte.putConSesion(
                mockMvc, "/api/admin/barberos/" + leo.getId() + "/acceso", """
                        {"correo":"leo@brooklyn.pe","contrasena":"%s"}
                        """.formatted("x".repeat(201)), sesionAdmin);
        assertEquals(400, estado(claveLarga));
        assertTrue(ApiPruebaSoporte.jsonCrudo(claveLarga, "$.errores.contrasena") != null);

        // Correo inválido: 400.
        MvcResult correoInvalido = ApiPruebaSoporte.putConSesion(
                mockMvc, "/api/admin/barberos/" + leo.getId() + "/acceso", """
                        {"correo":"no-es-correo","contrasena":"Barbero2026!"}
                        """, sesionAdmin);
        assertEquals(400, estado(correoInvalido));
        assertTrue(ApiPruebaSoporte.jsonCrudo(correoInvalido, "$.errores.correo") != null);
        assertEquals(1, usuarioRepository.count());

        // Crear acceso válido a Leo.
        MvcResult leoOk = ApiPruebaSoporte.putConSesion(
                mockMvc, "/api/admin/barberos/" + leo.getId() + "/acceso", """
                        {"correo":"leo@brooklyn.pe","contrasena":"Barbero2026!"}
                        """, sesionAdmin);
        assertEquals(200, estado(leoOk), cuerpo(leoOk));

        // Correo ya usado por Leo en otro barbero del mismo negocio: 409.
        MvcResult daniDuplicado = ApiPruebaSoporte.putConSesion(
                mockMvc, "/api/admin/barberos/" + dani.getId() + "/acceso", """
                        {"correo":"  LEO@brooklyn.pe ","contrasena":"Barbero2026!"}
                        """, sesionAdmin);
        assertEquals(409, estado(daniDuplicado));
        assertEquals("Ya existe un usuario con ese correo en este negocio",
                ApiPruebaSoporte.json(daniDuplicado, "$.mensaje"));

        // Actualizar Leo con el correo del admin: 409 y Leo conserva su correo.
        MvcResult leoACorreoAdmin = ApiPruebaSoporte.putConSesion(
                mockMvc, "/api/admin/barberos/" + leo.getId() + "/acceso", """
                        {"correo":"admin@brooklyn.pe","contrasena":"Barbero2026!"}
                        """, sesionAdmin);
        assertEquals(409, estado(leoACorreoAdmin));
        assertEquals("leo@brooklyn.pe", usuarioRepository.findByBarberoId(leo.getId()).orElseThrow().getCorreo());
        assertEquals(2, usuarioRepository.count());

        // Barbero inexistente: 404.
        MvcResult inexistente = ApiPruebaSoporte.putConSesion(
                mockMvc, "/api/admin/barberos/999999/acceso", """
                        {"correo":"nadie@brooklyn.pe","contrasena":"Barbero2026!"}
                        """, sesionAdmin);
        assertEquals(404, estado(inexistente));
        assertEquals("Barbero no encontrado", ApiPruebaSoporte.json(inexistente, "$.mensaje"));

        // JSON ilegible: 400.
        MvcResult malJson = ApiPruebaSoporte.putConSesion(
                mockMvc, "/api/admin/barberos/" + dani.getId() + "/acceso", "{", sesionAdmin);
        assertEquals(400, estado(malJson));
        assertEquals("Solicitud inválida", ApiPruebaSoporte.json(malJson, "$.mensaje"));
    }

    @Test
    void elMismoCorreoDeBarberoEnOtroNegocioSePermitePeroElLoginFallaCerrado() throws Exception {
        Negocio negocioA = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocioA);
        Barbero leoA = guardarBarbero(negocioA, "Leo");
        Negocio negocioB = guardarNegocio("otra", "Otra Barbería");
        guardarAdmin(negocioB, "admin@otra.pe", "OtraClave2026!", "Admin B", RolUsuario.DUENO, true);
        Barbero leoB = guardarBarbero(negocioB, "Leo");

        SesionPrueba sesionA = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");
        SesionPrueba sesionB = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@otra.pe", "OtraClave2026!");

        MvcResult enA = ApiPruebaSoporte.putConSesion(
                mockMvc, "/api/admin/barberos/" + leoA.getId() + "/acceso", """
                        {"correo":"leo@brooklyn.pe","contrasena":"Barbero2026!"}
                        """, sesionA);
        assertEquals(200, estado(enA), cuerpo(enA));

        // Antes del duplicado el login del barbero funciona.
        assertEquals(200, estado(ApiPruebaSoporte.login(mockMvc, "leo@brooklyn.pe", "Barbero2026!",
                ApiPruebaSoporte.obtenerCsrf(mockMvc))));

        // El mismo correo en otro negocio está permitido por la unicidad (negocio_id, correo).
        MvcResult enB = ApiPruebaSoporte.putConSesion(
                mockMvc, "/api/admin/barberos/" + leoB.getId() + "/acceso", """
                        {"correo":"leo@brooklyn.pe","contrasena":"OtraClave2027!"}
                        """, sesionB);
        assertEquals(200, estado(enB), cuerpo(enB));
        assertEquals(2, usuarioRepository.findByCorreoConNegocio("leo@brooklyn.pe").size());

        // Con el correo repetido en dos negocios, el login v1 falla cerrado.
        MvcResult ambiguo = ApiPruebaSoporte.login(mockMvc, "leo@brooklyn.pe", "Barbero2026!",
                ApiPruebaSoporte.obtenerCsrf(mockMvc));
        assertEquals(401, estado(ambiguo));
        assertEquals("{\"mensaje\":\"Credenciales inválidas\"}", cuerpo(ambiguo));
    }

    @Test
    void eliminarBarberoConAccesoDevuelve409YExplicacion() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocio);
        Barbero leo = guardarBarbero(negocio, "Leo");
        guardarUsuarioBarbero(negocio, leo, "leo@brooklyn.pe", "Barbero2026!", true);
        Barbero dani = guardarBarbero(negocio, "Dani");
        SesionPrueba sesion = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");

        MvcResult conAcceso = ApiPruebaSoporte.deleteConSesion(
                mockMvc, "/api/admin/barberos/" + leo.getId(), sesion);
        assertEquals(409, estado(conAcceso));
        String mensaje = ApiPruebaSoporte.json(conAcceso, "$.mensaje");
        assertTrue(mensaje.contains("Leo") && mensaje.contains("acceso al panel") && mensaje.contains("leo@brooklyn.pe"),
                "mensaje claro con nombre y correo: " + mensaje);
        assertTrue(barberoRepository.findById(leo.getId()).isPresent());
        assertEquals(2, usuarioRepository.count(), "admin + acceso de Leo");

        // Sin acceso sí se puede borrar (204).
        MvcResult sinAcceso = ApiPruebaSoporte.deleteConSesion(
                mockMvc, "/api/admin/barberos/" + dani.getId(), sesion);
        assertEquals(204, estado(sinAcceso));
        assertTrue(barberoRepository.findById(dani.getId()).isEmpty());
        assertEquals(1, barberoRepository.count());
        assertEquals(2, usuarioRepository.count());
    }

    private static int estado(MvcResult resultado) {
        return resultado.getResponse().getStatus();
    }

    private static String cuerpo(MvcResult resultado) throws Exception {
        return ApiPruebaSoporte.cuerpo(resultado);
    }
}
