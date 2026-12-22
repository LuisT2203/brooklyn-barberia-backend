package pe.terandigital.barberia.agenda;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalTime;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.Cookie;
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

import pe.terandigital.barberia.model.HorarioNegocio;
/**
 * Horario semanal del negocio y de los barberos: contrato, reemplazo transaccional, validaciones,
 * copia al crear un barbero, permisos y aislamiento multi-negocio.
 */
@SpringBootTest
@AutoConfigureMockMvc
class HorarioAgendaIntegracionTest extends BaseIntegracionTest {

    private static final String NEGOCIO = "/api/admin/horarios/negocio";

    @Autowired
    private MockMvc mockMvc;

    private static String barberoRuta(Long id) {
        return "/api/admin/barberos/" + id + "/horarios";
    }

    // ------------------------------------------------------------------ Negocio

    @Test
    void horarioDelNegocioSeReemplazaCompletoSeOrdenaYNoTocaBarberos() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocio);
        Barbero leo = guardarBarbero(negocio, "Leo");
        // Horario previo del barbero (directo en base) para comprobar que el PUT del negocio no lo toca.
        jdbcTemplate.update(
                "INSERT INTO horario_barbero (negocio_id, barbero_id, dia_semana, hora_inicio, hora_fin) VALUES (?, ?, 1, '09:00', '13:00')",
                negocio.getId(), leo.getId());
        SesionPrueba sesion = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");

        // Inicialmente vacío → cerrado siempre.
        mockMvc.perform(get(NEGOCIO).session(sesion.sesion()))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.tramos", hasSize(0)));

        // PUT con tramos desordenados, tramos partidos y dos tramos que se tocan (14:00: permitido).
        MvcResult guardado = ApiPruebaSoporte.putConSesion(mockMvc, NEGOCIO, """
                {"tramos":[
                  {"diaSemana":7,"horaInicio":"10:00","horaFin":"15:00"},
                  {"diaSemana":1,"horaInicio":"16:00","horaFin":"21:00"},
                  {"diaSemana":1,"horaInicio":"10:00","horaFin":"14:00"},
                  {"diaSemana":1,"horaInicio":"14:00","horaFin":"16:00"},
                  {"diaSemana":3,"horaInicio":"09:00","horaFin":"13:00"}
                ]}
                """, sesion);
        assertEquals(200, estado(guardado), cuerpo(guardado));
        String body = cuerpo(guardado);
        assertTrue(body.contains("\"horaInicio\":\"10:00\""), "horaInicio debe viajar como HH:mm: " + body);
        assertTrue(body.contains("\"horaFin\":\"15:00\""), "horaFin debe viajar como HH:mm: " + body);
        assertTrue(!body.contains("10:00:00"), "sin segundos cuando son cero: " + body);

        // Ordenado por día y hora de inicio.
        mockMvc.perform(get(NEGOCIO).session(sesion.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tramos", hasSize(5)))
                .andExpect(jsonPath("$.tramos[*].diaSemana", contains(1, 1, 1, 3, 7)))
                .andExpect(jsonPath("$.tramos[0].horaInicio").value("10:00"))
                .andExpect(jsonPath("$.tramos[0].horaFin").value("14:00"))
                .andExpect(jsonPath("$.tramos[1].horaInicio").value("14:00"))
                .andExpect(jsonPath("$.tramos[1].horaFin").value("16:00"))
                .andExpect(jsonPath("$.tramos[2].horaInicio").value("16:00"))
                .andExpect(jsonPath("$.tramos[2].horaFin").value("21:00"))
                .andExpect(jsonPath("$.tramos[3].diaSemana").value(3))
                .andExpect(jsonPath("$.tramos[3].horaInicio").value("09:00"))
                .andExpect(jsonPath("$.tramos[4].diaSemana").value(7))
                .andExpect(jsonPath("$.tramos[4].horaFin").value("15:00"));

        assertEquals(5, contarHorarioNegocio(negocio.getId()));
        List<HorarioNegocio> enBd =
                horarioNegocioRepository.findByNegocioIdOrderByDiaSemanaAscHoraInicioAscIdAsc(negocio.getId());
        assertEquals(LocalTime.of(10, 0), enBd.get(0).getHoraInicio());
        assertEquals(LocalTime.of(14, 0), enBd.get(0).getHoraFin());

        // Reemplazo completo: los tramos anteriores desaparecen (no se acumulan).
        MvcResult reemplazo = ApiPruebaSoporte.putConSesion(mockMvc, NEGOCIO, """
                {"tramos":[{"diaSemana":2,"horaInicio":"11:00","horaFin":"20:00"}]}
                """, sesion);
        assertEquals(200, estado(reemplazo), cuerpo(reemplazo));
        mockMvc.perform(get(NEGOCIO).session(sesion.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tramos", hasSize(1)))
                .andExpect(jsonPath("$.tramos[0].diaSemana").value(2))
                .andExpect(jsonPath("$.tramos[0].horaInicio").value("11:00"))
                .andExpect(jsonPath("$.tramos[0].horaFin").value("20:00"));
        assertEquals(1, contarHorarioNegocio(negocio.getId()));

        // Lista vacía = cerrado siempre.
        MvcResult vacio = ApiPruebaSoporte.putConSesion(mockMvc, NEGOCIO, "{\"tramos\":[]}", sesion);
        assertEquals(200, estado(vacio), cuerpo(vacio));
        assertEquals("{\"tramos\":[]}", cuerpo(vacio));
        assertEquals(0, contarHorarioNegocio(negocio.getId()));
        mockMvc.perform(get(NEGOCIO).session(sesion.sesion()))
                .andExpect(jsonPath("$.tramos", hasSize(0)));

        // El horario del barbero Leo quedó intacto durante todos los cambios del negocio.
        mockMvc.perform(get(barberoRuta(leo.getId())).session(sesion.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tramos", hasSize(1)))
                .andExpect(jsonPath("$.tramos[0].diaSemana").value(1))
                .andExpect(jsonPath("$.tramos[0].horaInicio").value("09:00"))
                .andExpect(jsonPath("$.tramos[0].horaFin").value("13:00"));
    }

    @Test
    void horarioDelNegocioRechazaSolapamientosDiaInvalidoYRangoInvalido() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocio);
        SesionPrueba sesion = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");

        // Dejar un horario válido guardado para comprobar que los intentos inválidos no lo pisan.
        MvcResult base = ApiPruebaSoporte.putConSesion(mockMvc, NEGOCIO, """
                {"tramos":[{"diaSemana":1,"horaInicio":"10:00","horaFin":"21:00"}]}
                """, sesion);
        assertEquals(200, estado(base), cuerpo(base));

        // Solapamiento en el mismo día: 400 con mensaje claro (no 500).
        MvcResult solapado = ApiPruebaSoporte.putConSesion(mockMvc, NEGOCIO, """
                {"tramos":[
                  {"diaSemana":1,"horaInicio":"10:00","horaFin":"14:00"},
                  {"diaSemana":1,"horaInicio":"13:30","horaFin":"18:00"}
                ]}
                """, sesion);
        assertEquals(400, estado(solapado), cuerpo(solapado));
        assertTrue(ApiPruebaSoporte.json(solapado, "$.mensaje").toLowerCase().contains("superponen"),
                "mensaje claro de superposición: " + cuerpo(solapado));

        // Solapamiento contenido (un tramo dentro de otro).
        MvcResult contenido = ApiPruebaSoporte.putConSesion(mockMvc, NEGOCIO, """
                {"tramos":[
                  {"diaSemana":2,"horaInicio":"10:00","horaFin":"20:00"},
                  {"diaSemana":2,"horaInicio":"12:00","horaFin":"14:00"}
                ]}
                """, sesion);
        assertEquals(400, estado(contenido), cuerpo(contenido));
        assertTrue(ApiPruebaSoporte.json(contenido, "$.mensaje").toLowerCase().contains("superponen"));

        // Tramos iguales también se superponen.
        MvcResult duplicado = ApiPruebaSoporte.putConSesion(mockMvc, NEGOCIO, """
                {"tramos":[
                  {"diaSemana":2,"horaInicio":"10:00","horaFin":"14:00"},
                  {"diaSemana":2,"horaInicio":"10:00","horaFin":"14:00"}
                ]}
                """, sesion);
        assertEquals(400, estado(duplicado), cuerpo(duplicado));

        // Día inválido (0 y 8): 400 con errores por campo.
        for (int dia : new int[] {0, 8, -1}) {
            MvcResult diaMalo = ApiPruebaSoporte.putConSesion(mockMvc, NEGOCIO, """
                    {"tramos":[{"diaSemana":%d,"horaInicio":"10:00","horaFin":"14:00"}]}
                    """.formatted(dia), sesion);
            assertEquals(400, estado(diaMalo), "día " + dia);
            assertEquals("Datos inválidos", ApiPruebaSoporte.json(diaMalo, "$.mensaje"));
            Map<String, Object> errores = ApiPruebaSoporte.jsonCrudo(diaMalo, "$.errores");
            assertTrue(errores.containsKey("tramos[0].diaSemana"),
                    "debe reportar tramos[0].diaSemana y fue: " + errores);
        }

        // inicio == fin y inicio > fin: 400 con mensaje claro.
        MvcResult iguales = ApiPruebaSoporte.putConSesion(mockMvc, NEGOCIO, """
                {"tramos":[{"diaSemana":1,"horaInicio":"10:00","horaFin":"10:00"}]}
                """, sesion);
        assertEquals(400, estado(iguales), cuerpo(iguales));
        assertTrue(ApiPruebaSoporte.json(iguales, "$.mensaje").toLowerCase().contains("anterior"));

        MvcResult invertido = ApiPruebaSoporte.putConSesion(mockMvc, NEGOCIO, """
                {"tramos":[{"diaSemana":1,"horaInicio":"18:00","horaFin":"10:00"}]}
                """, sesion);
        assertEquals(400, estado(invertido), cuerpo(invertido));
        assertTrue(ApiPruebaSoporte.json(invertido, "$.mensaje").toLowerCase().contains("anterior"));

        // Faltan campos obligatorios.
        MvcResult sinTramos = ApiPruebaSoporte.putConSesion(mockMvc, NEGOCIO, "{}", sesion);
        assertEquals(400, estado(sinTramos));
        assertEquals("Datos inválidos", ApiPruebaSoporte.json(sinTramos, "$.mensaje"));
        Map<String, Object> erroresSinTramos = ApiPruebaSoporte.jsonCrudo(sinTramos, "$.errores");
        assertTrue(erroresSinTramos.containsKey("tramos"), "errores: " + erroresSinTramos);

        MvcResult tramoVacio = ApiPruebaSoporte.putConSesion(mockMvc, NEGOCIO, """
                {"tramos":[{}]}
                """, sesion);
        assertEquals(400, estado(tramoVacio));
        Map<String, Object> erroresTramo = ApiPruebaSoporte.jsonCrudo(tramoVacio, "$.errores");
        assertTrue(erroresTramo.containsKey("tramos[0].diaSemana"));
        assertTrue(erroresTramo.containsKey("tramos[0].horaInicio"));
        assertTrue(erroresTramo.containsKey("tramos[0].horaFin"));

        MvcResult tramoNull = ApiPruebaSoporte.putConSesion(mockMvc, NEGOCIO, """
                {"tramos":[null]}
                """, sesion);
        assertEquals(400, estado(tramoNull), cuerpo(tramoNull));

        // Hora con formato inválido y JSON ilegible: 400.
        MvcResult horaInvalida = ApiPruebaSoporte.putConSesion(mockMvc, NEGOCIO, """
                {"tramos":[{"diaSemana":1,"horaInicio":"25:99","horaFin":"10:00"}]}
                """, sesion);
        assertEquals(400, estado(horaInvalida));
        assertEquals("Solicitud inválida", ApiPruebaSoporte.json(horaInvalida, "$.mensaje"));

        MvcResult malJson = ApiPruebaSoporte.putConSesion(mockMvc, NEGOCIO, "{", sesion);
        assertEquals(400, estado(malJson));
        assertEquals("Solicitud inválida", ApiPruebaSoporte.json(malJson, "$.mensaje"));

        // El horario válido inicial sigue intacto (1 fila, lunes 10:00–21:00).
        assertEquals(1, contarHorarioNegocio(negocio.getId()));
        mockMvc.perform(get(NEGOCIO).session(sesion.sesion()))
                .andExpect(jsonPath("$.tramos", hasSize(1)))
                .andExpect(jsonPath("$.tramos[0].horaInicio").value("10:00"))
                .andExpect(jsonPath("$.tramos[0].horaFin").value("21:00"));
    }

    // ------------------------------------------------------------------ Barbero

    @Test
    void horarioDelBarberoSeGuardaPorSeparadoYDevuelve404SiEsDeOtroNegocio() throws Exception {
        Negocio negocioA = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocioA);
        Barbero leo = guardarBarbero(negocioA, "Leo", true, 1);
        Barbero dani = guardarBarbero(negocioA, "Dani", true, 2);

        Negocio negocioB = guardarNegocio("otra", "Otra Barbería");
        guardarAdmin(negocioB, "admin@otra.pe", "OtraClave2026!", "Admin B", RolUsuario.DUENO, true);
        Barbero santi = guardarBarbero(negocioB, "Santi", true, 1);

        SesionPrueba sesionA = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");
        SesionPrueba sesionB = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@otra.pe", "OtraClave2026!");

        // GET inicial del barbero: lista vacía (sin horario = días cerrados).
        mockMvc.perform(get(barberoRuta(leo.getId())).session(sesionA.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tramos", hasSize(0)));

        // PUT múltiples tramos para Leo.
        MvcResult guardadoLeo = ApiPruebaSoporte.putConSesion(mockMvc, barberoRuta(leo.getId()), """
                {"tramos":[
                  {"diaSemana":6,"horaInicio":"10:00","horaFin":"18:00"},
                  {"diaSemana":1,"horaInicio":"10:00","horaFin":"14:00"},
                  {"diaSemana":1,"horaInicio":"16:00","horaFin":"21:00"}
                ]}
                """, sesionA);
        assertEquals(200, estado(guardadoLeo), cuerpo(guardadoLeo));
        assertTrue(cuerpo(guardadoLeo).contains("\"horaInicio\":\"10:00\""));

        mockMvc.perform(get(barberoRuta(leo.getId())).session(sesionA.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tramos", hasSize(3)))
                .andExpect(jsonPath("$.tramos[*].diaSemana", contains(1, 1, 6)))
                .andExpect(jsonPath("$.tramos[0].horaFin").value("14:00"))
                .andExpect(jsonPath("$.tramos[1].horaInicio").value("16:00"))
                .andExpect(jsonPath("$.tramos[2].horaFin").value("18:00"));

        // Dani no se ve afectado; reemplazar el de Dani no cambia el de Leo.
        MvcResult guardadoDani = ApiPruebaSoporte.putConSesion(mockMvc, barberoRuta(dani.getId()), """
                {"tramos":[{"diaSemana":2,"horaInicio":"12:00","horaFin":"19:00"}]}
                """, sesionA);
        assertEquals(200, estado(guardadoDani), cuerpo(guardadoDani));
        mockMvc.perform(get(barberoRuta(leo.getId())).session(sesionA.sesion()))
                .andExpect(jsonPath("$.tramos", hasSize(3)));

        // Validaciones del horario de barbero: solapamiento y rango → 400 sin tocar lo guardado.
        MvcResult solapado = ApiPruebaSoporte.putConSesion(mockMvc, barberoRuta(leo.getId()), """
                {"tramos":[
                  {"diaSemana":1,"horaInicio":"10:00","horaFin":"15:00"},
                  {"diaSemana":1,"horaInicio":"14:00","horaFin":"18:00"}
                ]}
                """, sesionA);
        assertEquals(400, estado(solapado));
        assertTrue(ApiPruebaSoporte.json(solapado, "$.mensaje").toLowerCase().contains("superponen"));

        MvcResult invertido = ApiPruebaSoporte.putConSesion(mockMvc, barberoRuta(leo.getId()), """
                {"tramos":[{"diaSemana":1,"horaInicio":"18:00","horaFin":"10:00"}]}
                """, sesionA);
        assertEquals(400, estado(invertido));
        assertTrue(ApiPruebaSoporte.json(invertido, "$.mensaje").toLowerCase().contains("anterior"));
        mockMvc.perform(get(barberoRuta(leo.getId())).session(sesionA.sesion()))
                .andExpect(jsonPath("$.tramos", hasSize(3)));

        // Reemplazo por lista vacía deja al barbero sin horario.
        MvcResult vacio = ApiPruebaSoporte.putConSesion(mockMvc, barberoRuta(dani.getId()), """
                {"tramos":[]}
                """, sesionA);
        assertEquals(200, estado(vacio), cuerpo(vacio));
        mockMvc.perform(get(barberoRuta(dani.getId())).session(sesionA.sesion()))
                .andExpect(jsonPath("$.tramos", hasSize(0)));

        // Barbero de otro negocio o inexistente: 404 sin revelar cuál.
        assertEquals(404, estado(ApiPruebaSoporte.getConSesion(mockMvc, barberoRuta(santi.getId()), sesionA)));
        MvcResult editarAjeno = ApiPruebaSoporte.putConSesion(mockMvc, barberoRuta(santi.getId()), """
                {"tramos":[{"diaSemana":1,"horaInicio":"08:00","horaFin":"09:00"}]}
                """, sesionA);
        assertEquals(404, estado(editarAjeno));
        assertEquals("Barbero no encontrado", ApiPruebaSoporte.json(editarAjeno, "$.mensaje"));
        assertEquals(404, estado(ApiPruebaSoporte.getConSesion(mockMvc, barberoRuta(999999L), sesionA)));
        MvcResult editarInexistente = ApiPruebaSoporte.putConSesion(mockMvc, barberoRuta(999999L), """
                {"tramos":[]}
                """, sesionA);
        assertEquals(404, estado(editarInexistente));

        // Santi sigue sin horario y el negocio B puede editar el suyo sin ver los de A.
        mockMvc.perform(get(barberoRuta(santi.getId())).session(sesionB.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tramos", hasSize(0)));
        MvcResult santiEnB = ApiPruebaSoporte.putConSesion(mockMvc, barberoRuta(santi.getId()), """
                {"tramos":[{"diaSemana":3,"horaInicio":"09:00","horaFin":"17:00"}]}
                """, sesionB);
        assertEquals(200, estado(santiEnB), cuerpo(santiEnB));
        assertEquals(404, estado(ApiPruebaSoporte.getConSesion(mockMvc, barberoRuta(santi.getId()), sesionA)));
    }

    @Test
    void crearBarberoCopiaElHorarioDelNegocioSiTieneTramos() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocio);
        SesionPrueba sesion = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");

        // 1) Negocio sin horario: el barbero nuevo queda sin horario (todos los días cerrados).
        MvcResult creadoSinHorario = ApiPruebaSoporte.postConSesion(mockMvc, "/api/admin/barberos", """
                {"nombre":"SinHorario","activo":true,"orden":1}
                """, sesion);
        assertEquals(201, estado(creadoSinHorario), cuerpo(creadoSinHorario));
        long idSinHorario = ((Number) ApiPruebaSoporte.jsonCrudo(creadoSinHorario, "$.id")).longValue();
        mockMvc.perform(get(barberoRuta(idSinHorario)).session(sesion.sesion()))
                .andExpect(jsonPath("$.tramos", hasSize(0)));

        // 2) Se define el horario del negocio (dos tramos, incluido un día partido).
        MvcResult horario = ApiPruebaSoporte.putConSesion(mockMvc, NEGOCIO, """
                {"tramos":[
                  {"diaSemana":1,"horaInicio":"10:00","horaFin":"14:00"},
                  {"diaSemana":1,"horaInicio":"16:00","horaFin":"21:00"},
                  {"diaSemana":7,"horaInicio":"10:00","horaFin":"15:00"}
                ]}
                """, sesion);
        assertEquals(200, estado(horario), cuerpo(horario));

        // 3) Barbero nuevo: hereda exactamente el horario del negocio.
        MvcResult creado = ApiPruebaSoporte.postConSesion(mockMvc, "/api/admin/barberos", """
                {"nombre":"Leo","activo":true,"orden":2}
                """, sesion);
        assertEquals(201, estado(creado), cuerpo(creado));
        long leoId = ((Number) ApiPruebaSoporte.jsonCrudo(creado, "$.id")).longValue();

        mockMvc.perform(get(barberoRuta(leoId)).session(sesion.sesion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tramos", hasSize(3)))
                .andExpect(jsonPath("$.tramos[*].diaSemana", contains(1, 1, 7)))
                .andExpect(jsonPath("$.tramos[0].horaInicio").value("10:00"))
                .andExpect(jsonPath("$.tramos[0].horaFin").value("14:00"))
                .andExpect(jsonPath("$.tramos[1].horaInicio").value("16:00"))
                .andExpect(jsonPath("$.tramos[1].horaFin").value("21:00"))
                .andExpect(jsonPath("$.tramos[2].horaInicio").value("10:00"))
                .andExpect(jsonPath("$.tramos[2].horaFin").value("15:00"));

        // 4) Cambiar después el horario del negocio no modifica al barbero ya creado.
        MvcResult nuevoNegocio = ApiPruebaSoporte.putConSesion(mockMvc, NEGOCIO, """
                {"tramos":[{"diaSemana":2,"horaInicio":"08:00","horaFin":"12:00"}]}
                """, sesion);
        assertEquals(200, estado(nuevoNegocio), cuerpo(nuevoNegocio));
        mockMvc.perform(get(barberoRuta(leoId)).session(sesion.sesion()))
                .andExpect(jsonPath("$.tramos", hasSize(3)))
                .andExpect(jsonPath("$.tramos[0].diaSemana").value(1));

        // 5) Otro barbero nuevo copia el horario vigente actual (martes 08:00–12:00).
        MvcResult creado2 = ApiPruebaSoporte.postConSesion(mockMvc, "/api/admin/barberos", """
                {"nombre":"Dani","activo":true,"orden":3}
                """, sesion);
        assertEquals(201, estado(creado2), cuerpo(creado2));
        long daniId = ((Number) ApiPruebaSoporte.jsonCrudo(creado2, "$.id")).longValue();
        mockMvc.perform(get(barberoRuta(daniId)).session(sesion.sesion()))
                .andExpect(jsonPath("$.tramos", hasSize(1)))
                .andExpect(jsonPath("$.tramos[0].diaSemana").value(2))
                .andExpect(jsonPath("$.tramos[0].horaInicio").value("08:00"))
                .andExpect(jsonPath("$.tramos[0].horaFin").value("12:00"));

        assertEquals(3, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM horario_barbero WHERE barbero_id = ?", Integer.class, leoId));
        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM horario_barbero WHERE barbero_id = ?", Integer.class, idSinHorario));
    }

    @Test
    void horariosExigenSesionDuenoYCsrf() throws Exception {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocio);
        Barbero leo = guardarBarbero(negocio, "Leo");
        guardarUsuarioBarbero(negocio, leo, "leo@brooklyn.pe", "Barbero2026!", true);
        String body = "{\"tramos\":[{\"diaSemana\":1,\"horaInicio\":\"10:00\",\"horaFin\":\"14:00\"}]}";

        // Sin sesión: 401 JSON en los 4 endpoints (mutaciones con CSRF válido pero sin sesión).
        Cookie csrf = ApiPruebaSoporte.obtenerCsrf(mockMvc);
        for (String ruta : new String[] {NEGOCIO, barberoRuta(leo.getId())}) {
            mockMvc.perform(get(ruta))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.mensaje").value("No autenticado"));
            MvcResult sinSesion = mockMvc.perform(ApiPruebaSoporte.putJson(ruta, body, csrf))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.mensaje").value("No autenticado"))
                    .andReturn();
            assertEquals(401, estado(sinSesion));
        }

        // BARBERO: 403 en los 4 endpoints.
        SesionPrueba sesionBarbero = ApiPruebaSoporte.iniciarSesion(mockMvc, "leo@brooklyn.pe", "Barbero2026!");
        for (String ruta : new String[] {NEGOCIO, barberoRuta(leo.getId())}) {
            mockMvc.perform(get(ruta).session(sesionBarbero.sesion()))
                    .andExpect(status().isForbidden())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andExpect(jsonPath("$.mensaje").value("Acceso denegado"));
            MvcResult barberoPut = ApiPruebaSoporte.putConSesion(mockMvc, ruta, body, sesionBarbero);
            assertEquals(403, estado(barberoPut));
            assertEquals("Acceso denegado", ApiPruebaSoporte.json(barberoPut, "$.mensaje"));
        }

        // Dueño sin CSRF: 403 y nada guardado.
        SesionPrueba sesionDueno = ApiPruebaSoporte.iniciarSesion(mockMvc, "admin@brooklyn.pe", "Brooklyn2026!");
        for (String ruta : new String[] {NEGOCIO, barberoRuta(leo.getId())}) {
            MvcResult sinCsrf = mockMvc.perform(put(ruta)
                            .session(sesionDueno.sesion())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.mensaje").value("Token CSRF inválido o ausente"))
                    .andReturn();
            assertEquals(403, estado(sinCsrf));
        }
        assertEquals(0, contarHorarioNegocio(negocio.getId()));
        assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM horario_barbero", Integer.class));
    }

    private int contarHorarioNegocio(Long negocioId) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM horario_negocio WHERE negocio_id = ?", Integer.class, negocioId);
    }

    private static int estado(MvcResult resultado) {
        return resultado.getResponse().getStatus();
    }

    private static String cuerpo(MvcResult resultado) throws Exception {
        return ApiPruebaSoporte.cuerpo(resultado);
    }
}
