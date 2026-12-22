package pe.terandigital.barberia.datos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;

import pe.terandigital.barberia.model.HorarioBarbero;
import pe.terandigital.barberia.model.HorarioNegocio;
import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.config.AppProperties;
import pe.terandigital.barberia.bootstrap.DemoDataSeeder;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.model.Servicio;
import pe.terandigital.barberia.soporte.BaseIntegracionTest;
import pe.terandigital.barberia.model.RolUsuario;
import pe.terandigital.barberia.model.Usuario;

import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.model.EstadoCita;
import pe.terandigital.barberia.service.FidelidadBackfillService;
import pe.terandigital.barberia.service.TarjetaCredencialService;
import pe.terandigital.barberia.util.TiempoNegocio;
/**
 * Restricciones de base de datos (unicidad, FK, CHECK, cascadas) y comportamiento del seed demo.
 */
@SpringBootTest
class DatosYSeedTest extends BaseIntegracionTest {

    @Autowired
    private AppProperties propiedades;

    @Autowired
    private pe.terandigital.barberia.service.TarjetaCredencialService tarjetaCredencialService;

    @Autowired
    private pe.terandigital.barberia.service.FidelidadBackfillService fidelidadBackfillService;

    private DemoDataSeeder seeder(boolean activo) {
        return new DemoDataSeeder(
                negocioRepository,
                usuarioRepository,
                servicioRepository,
                barberoRepository,
                horarioNegocioRepository,
                horarioBarberoRepository,
                clienteRepository,
                citaRepository,
                tarjetaCredencialService,
                fidelidadBackfillService,
                passwordEncoder,
                new AppProperties(activo, propiedades.auth()),
                java.time.Clock.fixed(java.time.Instant.parse("2026-12-20T15:00:00Z"), java.time.ZoneOffset.UTC));
    }

    @Test
    void elPasswordEncoderUsaBcryptConFuerza12() {
        String hash = passwordEncoder.encode("Brooklyn2026!");
        assertTrue(hash.matches("^\\$2[aby]\\$12\\$[./A-Za-z0-9]{53}$"),
                "El hash debe ser BCrypt con costo 12 y fue: " + hash.substring(0, 7));
        assertTrue(passwordEncoder.matches("Brooklyn2026!", hash));
    }

    @Test
    void correoUnicoDentroDelMismoNegocio() {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(negocio);

        Usuario duplicado = new Usuario(
                negocio, "admin@brooklyn.pe", passwordEncoder.encode("OtraClave2026!"), "Otro Admin", RolUsuario.DUENO);

        assertThrows(DataIntegrityViolationException.class, () -> usuarioRepository.saveAndFlush(duplicado));
        assertEquals(1, usuarioRepository.count());
    }

    @Test
    void elMismoCorreoEnOtroNegocioEstaPermitido() {
        Negocio negocioA = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        Negocio negocioB = guardarNegocio("otra", "Otra Barbería");
        guardarAdminDemo(negocioA);
        Usuario adminB = guardarAdmin(
                negocioB, "admin@brooklyn.pe", "OtraClave2026!", "Admin B", RolUsuario.DUENO, true);

        assertNotNull(adminB.getId());
        assertEquals(2, usuarioRepository.count());
        assertEquals(2, usuarioRepository.findByCorreoConNegocio("admin@brooklyn.pe").size());
        assertTrue(usuarioRepository.findByNegocioIdAndCorreo(negocioA.getId(), "admin@brooklyn.pe").isPresent());
        assertTrue(usuarioRepository.findByNegocioIdAndCorreo(negocioB.getId(), "admin@brooklyn.pe").isPresent());
    }

    @Test
    void elCorreoSeGuardaNormalizadoEnMinusculas() {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        Usuario admin = guardarAdmin(
                negocio, "  Admin@Brooklyn.PE ", "Brooklyn2026!", "Admin", RolUsuario.DUENO, true);

        Usuario guardado = usuarioRepository.findById(admin.getId()).orElseThrow();
        assertEquals("admin@brooklyn.pe", guardado.getCorreo());
    }

    @Test
    void slugEsUnicoEntreNegocios() {
        guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        Negocio duplicado = new Negocio("brooklyn", "Otra Brooklyn", "Av. Siempre Viva 123", "+51999999999", "#FFD62E");

        assertThrows(DataIntegrityViolationException.class, () -> negocioRepository.saveAndFlush(duplicado));
        assertEquals(1, negocioRepository.count());
    }

    @Test
    void noSePuedeEliminarUnNegocioConUsuariosBarberosOServicios() {
        Negocio conUsuario = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        guardarAdminDemo(conUsuario);
        assertThrows(DataIntegrityViolationException.class, () -> negocioRepository.deleteById(conUsuario.getId()));
        assertEquals(1, usuarioRepository.count());

        limpiarDatosDePrueba();

        Negocio conBarbero = guardarNegocio("otro", "Otra Barbería");
        guardarBarbero(conBarbero, "Leo");
        assertThrows(DataIntegrityViolationException.class, () -> negocioRepository.deleteById(conBarbero.getId()));
        assertEquals(1, barberoRepository.count());

        limpiarDatosDePrueba();

        Negocio conServicio = guardarNegocio("tercero", "Tercera Barbería");
        guardarServicio(conServicio, "Corte clásico", "25.00", 30, 1, true);
        assertThrows(DataIntegrityViolationException.class, () -> negocioRepository.deleteById(conServicio.getId()));
        assertEquals(1, servicioRepository.count());
    }

    @Test
    void nombreDeServicioEsUnicoPorNegocioYPermitidoEnOtro() {
        Negocio negocioA = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        Negocio negocioB = guardarNegocio("otra", "Otra Barbería");
        guardarServicio(negocioA, "Corte clásico", "25.00", 30, 1, true);

        Servicio duplicado = new Servicio(
                negocioA, "Corte clásico", "Otro", new BigDecimal("30.00"), 40, null, null, true, 2);
        assertThrows(DataIntegrityViolationException.class, () -> servicioRepository.saveAndFlush(duplicado));

        Servicio enOtro = guardarServicio(negocioB, "Corte clásico", "25.00", 30, 1, true);
        assertNotNull(enOtro.getId());
        assertEquals(2, servicioRepository.count());
    }

    @Test
    void unBarberoNoPuedeTenerDosUsuariosDeAcceso() {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        Barbero leo = guardarBarbero(negocio, "Leo");
        guardarUsuarioBarbero(negocio, leo, "leo@brooklyn.pe", "Barbero2026!", true);

        Usuario segundo = new Usuario(
                negocio, "leo2@brooklyn.pe", passwordEncoder.encode("Barbero2026!"), "Leo", RolUsuario.BARBERO);
        segundo.setBarbero(leo);
        assertThrows(DataIntegrityViolationException.class, () -> usuarioRepository.saveAndFlush(segundo));
        assertEquals(1, usuarioRepository.count());
    }

    @Test
    void servicioBarberoSeBorraEnCascadaYSusCheckSeCumplen() {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        Servicio servicio = guardarServicio(negocio, "Corte clásico", "25.00", 30, 1, true);
        Barbero leo = guardarBarbero(negocio, "Leo");
        Barbero dani = guardarBarbero(negocio, "Dani");
        asignarDirecto(servicio.getId(), leo.getId());
        asignarDirecto(servicio.getId(), dani.getId());
        assertEquals(2, barberosDeServicioEnBd(servicio.getId()).size());

        // Borrar el barbero elimina sus vínculos en servicio_barbero (ON DELETE CASCADE).
        jdbcTemplate.update("DELETE FROM barbero WHERE id = ?", dani.getId());
        assertEquals(List.of(leo.getId()), barberosDeServicioEnBd(servicio.getId()));

        // Borrar el servicio elimina los vínculos restantes.
        jdbcTemplate.update("DELETE FROM servicio WHERE id = ?", servicio.getId());
        assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM servicio_barbero", Integer.class));

        // Restricciones CHECK de precio y duración a nivel de base.
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(
                "INSERT INTO servicio (negocio_id, nombre, precio, duracion_min, activo, orden, creado_en, actualizado_en) "
                        + "VALUES (?, 'Precio negativo', -1.00, 30, TRUE, 1, NOW(6), NOW(6))",
                negocio.getId()));
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(
                "INSERT INTO servicio (negocio_id, nombre, precio, duracion_min, activo, orden, creado_en, actualizado_en) "
                        + "VALUES (?, 'Duración corta', 10.00, 4, TRUE, 1, NOW(6), NOW(6))",
                negocio.getId()));
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(
                "INSERT INTO servicio (negocio_id, nombre, precio, duracion_min, activo, orden, creado_en, actualizado_en) "
                        + "VALUES (?, 'Duración larga', 10.00, 241, TRUE, 1, NOW(6), NOW(6))",
                negocio.getId()));
    }

    @Test
    void seedDemoEsIdempotenteYCreaServiciosBarberosYAccesos() {
        DemoDataSeeder seeder = seeder(true);

        seeder.run(null);
        seeder.run(null);

        List<Negocio> negocios = negocioRepository.findAll();
        assertEquals(1, negocios.size());
        Negocio negocio = negocios.get(0);
        assertEquals("brooklyn", negocio.getSlug());
        assertEquals("Brooklyn Barbería 2.0", negocio.getNombre());
        assertEquals("Jr. Castilla 893, Magdalena del Mar, Lima", negocio.getDireccion());
        assertEquals("+51912559429", negocio.getTelefono());
        assertEquals("https://www.instagram.com/brooklynbarberia2.0/", negocio.getInstagramUrl());
        assertEquals("#C8FF3D", negocio.getColorMarca());
        assertEquals("America/Lima", negocio.getZonaHoraria());
        assertEquals("PEN", negocio.getMoneda());
        assertNotNull(negocio.getCreadoEn());
        assertNotNull(negocio.getActualizadoEn());
        // Defaults de agenda (Tajada 3): los mismos de la migración V3 y de Java.
        assertTrue(negocio.isAgendaPublicaActiva());
        assertEquals(15, negocio.getRetencionMin());
        assertEquals(30, negocio.getGranularidadMin());
        assertEquals(60, negocio.getAntelacionMinimaMin());
        assertEquals(30, negocio.getHorizonteDias());
        assertEquals(120, negocio.getVentanaCancelacionMin());
        assertEquals(1, negocio.getMaxCitasActivasTelefono());
        assertEquals(2, negocio.getUmbralNoShows());
        assertEquals(60, negocio.getResenaCooldownDias());

        // 6 servicios demo con orden, precio y duración esperados.
        List<Servicio> servicios = servicioRepository.findByNegocioIdOrderByOrdenAscNombreAscIdAsc(negocio.getId());
        assertEquals(6, servicios.size());
        Map<String, Servicio> porNombre = servicios.stream()
                .collect(java.util.stream.Collectors.toMap(Servicio::getNombre, s -> s));
        assertEquals(0, new BigDecimal("25.00").compareTo(porNombre.get("Corte clásico").getPrecio()));
        assertEquals(30, porNombre.get("Corte clásico").getDuracionMin());
        assertEquals(1, porNombre.get("Corte clásico").getOrden());
        assertEquals(0, new BigDecimal("40.00").compareTo(porNombre.get("Corte + barba").getPrecio()));
        assertEquals(50, porNombre.get("Corte + barba").getDuracionMin());
        assertEquals(2, porNombre.get("Corte + barba").getOrden());
        assertEquals(0, new BigDecimal("30.00").compareTo(porNombre.get("Corte fade").getPrecio()));
        assertEquals(40, porNombre.get("Corte fade").getDuracionMin());
        assertEquals(3, porNombre.get("Corte fade").getOrden());
        assertEquals(0, new BigDecimal("20.00").compareTo(porNombre.get("Barba").getPrecio()));
        assertEquals(25, porNombre.get("Barba").getDuracionMin());
        assertEquals(4, porNombre.get("Barba").getOrden());
        assertEquals(0, new BigDecimal("20.00").compareTo(porNombre.get("Corte niño").getPrecio()));
        assertEquals(30, porNombre.get("Corte niño").getDuracionMin());
        assertEquals(5, porNombre.get("Corte niño").getOrden());
        assertEquals(0, new BigDecimal("10.00").compareTo(porNombre.get("Cejas").getPrecio()));
        assertEquals(15, porNombre.get("Cejas").getDuracionMin());
        assertEquals(6, porNombre.get("Cejas").getOrden());
        assertTrue(servicios.stream().allMatch(Servicio::isActivo));
        assertTrue(servicios.stream().allMatch(s -> s.getDescripcion() != null && !s.getDescripcion().isBlank()));

        // 3 barberos demo en orden.
        List<Barbero> barberos = barberoRepository.findByNegocioIdOrderByOrdenAscNombreAscIdAsc(negocio.getId());
        assertEquals(List.of("Leo", "Dani", "Santi"), barberos.stream().map(Barbero::getNombre).toList());
        assertEquals(List.of(1, 2, 3), barberos.stream().map(Barbero::getOrden).toList());
        assertTrue(barberos.stream().allMatch(Barbero::isActivo));

        // Asignaciones: Leo 5, Dani 3, Santi 3 (11 vínculos en total).
        Map<String, Barbero> barberoPorNombre = barberos.stream()
                .collect(java.util.stream.Collectors.toMap(Barbero::getNombre, b -> b));
        assertEquals(11, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM servicio_barbero", Integer.class));
        assertEquals(List.of("Barba", "Cejas", "Corte + barba", "Corte clásico", "Corte fade"),
                nombresDeServiciosDe(barberoPorNombre.get("Leo").getId()));
        assertEquals(List.of("Corte clásico", "Corte fade", "Corte niño"),
                nombresDeServiciosDe(barberoPorNombre.get("Dani").getId()));
        assertEquals(List.of("Barba", "Corte + barba", "Corte fade"),
                nombresDeServiciosDe(barberoPorNombre.get("Santi").getId()));

        // Horario demo: 7 filas en horario_negocio (Lun–Sáb 10:00–21:00, Dom 10:00–15:00).
        List<HorarioNegocio> horarioNegocio =
                horarioNegocioRepository.findByNegocioIdOrderByDiaSemanaAscHoraInicioAscIdAsc(negocio.getId());
        assertEquals(7, horarioNegocio.size());
        assertEquals(List.of(1, 2, 3, 4, 5, 6, 7),
                horarioNegocio.stream().map(HorarioNegocio::getDiaSemana).toList());
        for (HorarioNegocio tramo : horarioNegocio) {
            assertEquals(LocalTime.of(10, 0), tramo.getHoraInicio(), "inicio día " + tramo.getDiaSemana());
            assertEquals(LocalTime.of(tramo.getDiaSemana() == 7 ? 15 : 21, 0), tramo.getHoraFin(),
                    "fin día " + tramo.getDiaSemana());
        }
        assertEquals(7, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM horario_negocio WHERE negocio_id = ?", Integer.class, negocio.getId()));

        // Cada uno de los 3 barberos tiene copiado el horario del negocio: 21 filas (3 × 7).
        assertEquals(21, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM horario_barbero", Integer.class));
        for (Barbero barbero : barberos) {
            List<HorarioBarbero> propios = horarioBarberoRepository
                    .findByNegocioIdAndBarberoIdOrderByDiaSemanaAscHoraInicioAscIdAsc(
                            negocio.getId(), barbero.getId());
            assertEquals(7, propios.size(), "horario de " + barbero.getNombre());
            assertEquals(List.of(1, 2, 3, 4, 5, 6, 7),
                    propios.stream().map(HorarioBarbero::getDiaSemana).toList());
            assertEquals(LocalTime.of(10, 0), propios.get(0).getHoraInicio());
            assertEquals(LocalTime.of(21, 0), propios.get(5).getHoraFin());
            assertEquals(LocalTime.of(15, 0), propios.get(6).getHoraFin());
        }
        // El seed no crea bloqueos demo.
        assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM bloqueo", Integer.class));

        // Usuarios: admin DUENO + 3 barberos BARBERO con barbero_id y BCrypt 12.
        assertEquals(4, usuarioRepository.count());
        Usuario admin = usuarioRepository.findByCorreoConNegocio("admin@brooklyn.pe").get(0);
        assertEquals("Administrador Brooklyn", admin.getNombre());
        assertEquals(RolUsuario.DUENO, admin.getRol());
        assertTrue(admin.isActivo());
        assertEquals(negocio.getId(), admin.getNegocio().getId());
        assertEquals(null, admin.getBarbero());
        assertTrue(admin.getContrasenaHash().matches("^\\$2[aby]\\$12\\$.{53}$"));
        assertTrue(passwordEncoder.matches("Brooklyn2026!", admin.getContrasenaHash()));

        for (String[] esperado : new String[][] {
                {"leo@brooklyn.pe", "Leo"},
                {"dani@brooklyn.pe", "Dani"},
                {"santi@brooklyn.pe", "Santi"}}) {
            Usuario acceso = usuarioRepository.findByCorreoConNegocio(esperado[0]).get(0);
            assertEquals(RolUsuario.BARBERO, acceso.getRol());
            assertTrue(acceso.isActivo());
            assertEquals(esperado[1], acceso.getNombre());
            assertEquals(negocio.getId(), acceso.getNegocio().getId());
            assertNotNull(acceso.getBarbero());
            assertEquals(esperado[1], acceso.getBarbero().getNombre());
            assertEquals(negocio.getId(), acceso.getBarbero().getNegocio().getId());
            assertTrue(acceso.getContrasenaHash().matches("^\\$2[aby]\\$12\\$.{53}$"));
            assertTrue(passwordEncoder.matches("Barbero2026!", acceso.getContrasenaHash()));
        }

        // Si el seed corre de nuevo, no duplica ni reescribe hashes.
        String hashAdminAntes = admin.getContrasenaHash();
        String hashLeoAntes = usuarioRepository.findByCorreoConNegocio("leo@brooklyn.pe").get(0).getContrasenaHash();
        seeder.run(null);
        assertEquals(6, servicioRepository.count());
        assertEquals(3, barberoRepository.count());
        assertEquals(4, usuarioRepository.count());
        assertEquals(11, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM servicio_barbero", Integer.class));
        assertEquals(7, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM horario_negocio", Integer.class));
        assertEquals(21, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM horario_barbero", Integer.class));
        assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM bloqueo", Integer.class));
        assertEquals(hashAdminAntes, usuarioRepository.findById(admin.getId()).orElseThrow().getContrasenaHash());
        assertEquals(hashLeoAntes,
                usuarioRepository.findByCorreoConNegocio("leo@brooklyn.pe").get(0).getContrasenaHash());
    }

    @Test
    void seedDemoCreaClientesYCitasDeHoySinSolapesYConEstadosVariados() {
        DemoDataSeeder seeder = seeder(true);
        seeder.run(null);

        Negocio negocio = negocioRepository.findBySlug("brooklyn").orElseThrow();
        assertEquals(7, clienteRepository.count());
        assertEquals(8, citaRepository.count());

        // Clientes demo con teléfonos ficticios +5190000000x válidos como celular peruano.
        List<pe.terandigital.barberia.model.Cliente> clientes = clienteRepository
                .findByNegocioIdOrderByNombreAscIdAsc(negocio.getId(), org.springframework.data.domain.PageRequest.of(0, 50));
        assertEquals(7, clientes.size());
        assertTrue(clientes.stream().allMatch(c -> c.getTelefonoE164().matches("^\\+5190000000\\d$")));
        assertTrue(clientes.stream().noneMatch(pe.terandigital.barberia.model.Cliente::estaBloqueado));
        assertTrue(clientes.stream().allMatch(c -> c.getNoShowTotal() == 0));

        // Las 8 citas demo caen en la fecha local de hoy (domingo 20/12/2026 con reloj fijo)
        // entre 10:00 y 13:30, que entra en el horario de domingo (10:00–15:00).
        java.time.ZoneId lima = pe.terandigital.barberia.util.TiempoNegocio.zona(negocio.getZonaHoraria());
        java.time.Instant desde = pe.terandigital.barberia.util.TiempoNegocio.aUtc(
                java.time.LocalDateTime.of(2026, 12, 20, 0, 0), lima);
        java.time.Instant hasta = pe.terandigital.barberia.util.TiempoNegocio.aUtc(
                java.time.LocalDateTime.of(2026, 12, 21, 0, 0), lima);
        List<pe.terandigital.barberia.model.Cita> citas = citaRepository.delDia(negocio.getId(), desde, hasta);
        assertEquals(8, citas.size());
        for (pe.terandigital.barberia.model.Cita cita : citas) {
            java.time.LocalDateTime inicioLocal = pe.terandigital.barberia.util.TiempoNegocio.aLocal(cita.getInicio(), lima);
            java.time.LocalDateTime finLocal = pe.terandigital.barberia.util.TiempoNegocio.aLocal(cita.getFin(), lima);
            assertEquals(java.time.LocalDate.of(2026, 12, 20), inicioLocal.toLocalDate());
            assertTrue(!inicioLocal.toLocalTime().isBefore(java.time.LocalTime.of(10, 0)));
            assertTrue(!finLocal.toLocalTime().isAfter(java.time.LocalTime.of(15, 0)));
            assertEquals(cita.getFin(), cita.getInicio().plusSeconds(cita.getDuracionMin() * 60L));
        }
        assertEquals(2, citas.stream().filter(c -> c.getEstado() == pe.terandigital.barberia.model.EstadoCita.COMPLETADA).count());
        assertEquals(1, citas.stream().filter(c -> c.getEstado() == pe.terandigital.barberia.model.EstadoCita.EN_ATENCION).count());
        assertEquals(5, citas.stream().filter(c -> c.getEstado() == pe.terandigital.barberia.model.EstadoCita.CONFIRMADA).count());
        List<pe.terandigital.barberia.model.Cita> conAviso = citas.stream()
                .filter(c -> c.getAvisoNoLlegaEn() != null).toList();
        assertEquals(1, conAviso.size());
        assertEquals(pe.terandigital.barberia.model.EstadoCita.CONFIRMADA, conAviso.get(0).getEstado());
        assertEquals(8, citas.stream().filter(c -> c.getPrecio() != null && c.getServicioNombre() != null).count());

        // Incluye a Leo, Dani y Santi y ningún barbero tiene citas solapadas.
        java.util.Set<String> barberosConCitas = citas.stream().map(c -> c.getBarbero().getNombre())
                .collect(java.util.stream.Collectors.toSet());
        assertEquals(java.util.Set.of("Leo", "Dani", "Santi"), barberosConCitas);
        for (String nombre : barberosConCitas) {
            List<pe.terandigital.barberia.model.Cita> propias = citas.stream()
                    .filter(c -> c.getBarbero().getNombre().equals(nombre))
                    .sorted(java.util.Comparator.comparing(pe.terandigital.barberia.model.Cita::getInicio))
                    .toList();
            for (int i = 1; i < propias.size(); i++) {
                assertTrue(!propias.get(i).getInicio().isBefore(propias.get(i - 1).getFin()),
                        "sin solapes para " + nombre);
            }
        }

        // Idempotente: correr de nuevo no duplica clientes ni citas.
        seeder.run(null);
        assertEquals(7, clienteRepository.count());
        assertEquals(8, citaRepository.count());
    }

    @Test
    void seedDemoCreaFidelidadCoherenteConTarjetasYSellosHistoricos() {
        DemoDataSeeder seeder = seeder(true);
        seeder.run(null);

        Negocio negocio = negocioRepository.findBySlug("brooklyn").orElseThrow();
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM tarjeta_fidelidad WHERE negocio_id = ?", Integer.class, negocio.getId()));
        assertEquals("Tarjeta de fidelidad", jdbcTemplate.queryForObject(
                "SELECT nombre FROM tarjeta_fidelidad WHERE negocio_id = ?", String.class, negocio.getId()));
        assertEquals(10, jdbcTemplate.queryForObject(
                "SELECT sellos_requeridos FROM tarjeta_fidelidad WHERE negocio_id = ?", Integer.class, negocio.getId()));
        assertEquals("Corte gratis", jdbcTemplate.queryForObject(
                "SELECT premio FROM tarjeta_fidelidad WHERE negocio_id = ?", String.class, negocio.getId()));
        assertEquals(true, jdbcTemplate.queryForObject(
                "SELECT activa FROM tarjeta_fidelidad WHERE negocio_id = ?", Boolean.class, negocio.getId()));

        // Los 7 clientes demo tienen token (43 chars) y código (6 chars sin ambiguos).
        List<String> tokens = jdbcTemplate.queryForList("SELECT tarjeta_token FROM cliente", String.class);
        List<String> codigos = jdbcTemplate.queryForList("SELECT tarjeta_codigo FROM cliente", String.class);
        assertEquals(7, tokens.size());
        assertEquals(7, new java.util.HashSet<>(tokens).size());
        assertEquals(7, new java.util.HashSet<>(codigos).size());
        assertTrue(tokens.stream().allMatch(t -> t != null && t.matches("^[A-Za-z0-9_-]{43}$")));
        assertTrue(codigos.stream().allMatch(c -> c != null && c.matches("^[ABCDEFGHJKMNPQRSTUVWXYZ23456789]{6}$")));

        // Un SELLO_CITA (+1, sistema) por cada una de las 2 citas COMPLETADA; ningún otro evento.
        assertEquals(2, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM evento_sello", Integer.class));
        assertEquals(2, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM evento_sello WHERE tipo = 'SELLO_CITA' AND delta = 1 AND usuario_id IS NULL AND clave_idempotencia IS NULL",
                Integer.class));
        assertEquals(2, jdbcTemplate.queryForObject(
                "SELECT COUNT(DISTINCT cita_id) FROM evento_sello WHERE cita_id IS NOT NULL", Integer.class));
        assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM auditoria", Integer.class));
        assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM bloqueo", Integer.class));
        // Dos clientes distintos (Juan P. y Bruno C.) con 1 sello cada uno; el resto en 0.
        assertEquals(2, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM (SELECT cliente_id FROM evento_sello GROUP BY cliente_id HAVING SUM(delta) = 1) x",
                Integer.class));

        // Re-ejecutar el seed no duplica ni cambia credenciales.
        String tokenAntes = tokens.get(0);
        seeder.run(null);
        assertEquals(7, clienteRepository.count());
        assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM tarjeta_fidelidad", Integer.class));
        assertEquals(2, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM evento_sello", Integer.class));
        assertTrue(jdbcTemplate.queryForList("SELECT tarjeta_token FROM cliente", String.class).contains(tokenAntes));
        assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM auditoria", Integer.class));
    }

    @Test
    void seedDemoSobreBaseConAdminExistenteSoloAgregaLoQueFalta() {
        // Simula la base real que ya tenía V1 + seed (negocio + admin) antes de la V2.
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        Usuario adminPrevio = guardarAdminDemo(negocio);
        String hashPrevio = adminPrevio.getContrasenaHash();

        seeder(true).run(null);

        assertEquals(1, negocioRepository.count());
        assertEquals(4, usuarioRepository.count());
        assertEquals(6, servicioRepository.count());
        assertEquals(3, barberoRepository.count());
        assertEquals(11, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM servicio_barbero", Integer.class));
        assertEquals(7, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM horario_negocio", Integer.class));
        assertEquals(21, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM horario_barbero", Integer.class));
        Usuario admin = usuarioRepository.findById(adminPrevio.getId()).orElseThrow();
        assertEquals(hashPrevio, admin.getContrasenaHash(), "el admin existente no se toca");
        assertEquals(RolUsuario.DUENO, admin.getRol());
    }

    @Test
    void restriccionesDeBaseDeHorariosBloqueosYConfiguracion() {
        Negocio negocio = guardarNegocio("brooklyn", "Brooklyn Barbería 2.0");
        Barbero leo = guardarBarbero(negocio, "Leo");
        Barbero dani = guardarBarbero(negocio, "Dani");

        // CHECK de granularidad y rangos en negocio (granularidad ∈ {15, 30, 60}).
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(
                "UPDATE negocio SET granularidad_min = 20 WHERE id = ?", negocio.getId()));
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(
                "UPDATE negocio SET granularidad_min = 45 WHERE id = ?", negocio.getId()));
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(
                "UPDATE negocio SET retencion_min = 0 WHERE id = ?", negocio.getId()));
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(
                "UPDATE negocio SET horizonte_dias = 366 WHERE id = ?", negocio.getId()));
        jdbcTemplate.update("UPDATE negocio SET granularidad_min = 60 WHERE id = ?", negocio.getId());
        assertEquals(60, negocioRepository.findById(negocio.getId()).orElseThrow().getGranularidadMin());
        jdbcTemplate.update("UPDATE negocio SET granularidad_min = 30 WHERE id = ?", negocio.getId());

        // CHECK de horario_negocio: día 1..7, hora_inicio < hora_fin.
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(
                "INSERT INTO horario_negocio (negocio_id, dia_semana, hora_inicio, hora_fin) VALUES (?, 0, '10:00', '21:00')",
                negocio.getId()));
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(
                "INSERT INTO horario_negocio (negocio_id, dia_semana, hora_inicio, hora_fin) VALUES (?, 8, '10:00', '21:00')",
                negocio.getId()));
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(
                "INSERT INTO horario_negocio (negocio_id, dia_semana, hora_inicio, hora_fin) VALUES (?, 1, '21:00', '10:00')",
                negocio.getId()));
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(
                "INSERT INTO horario_negocio (negocio_id, dia_semana, hora_inicio, hora_fin) VALUES (?, 1, '10:00', '10:00')",
                negocio.getId()));
        jdbcTemplate.update(
                "INSERT INTO horario_negocio (negocio_id, dia_semana, hora_inicio, hora_fin) VALUES (?, 1, '10:00', '21:00')",
                negocio.getId());
        assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM horario_negocio", Integer.class));

        // CHECK de horario_barbero: día 1..7, hora_inicio < hora_fin.
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(
                "INSERT INTO horario_barbero (negocio_id, barbero_id, dia_semana, hora_inicio, hora_fin) VALUES (?, ?, 9, '10:00', '21:00')",
                negocio.getId(), leo.getId()));
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(
                "INSERT INTO horario_barbero (negocio_id, barbero_id, dia_semana, hora_inicio, hora_fin) VALUES (?, ?, 2, '18:00', '09:00')",
                negocio.getId(), leo.getId()));
        jdbcTemplate.update(
                "INSERT INTO horario_barbero (negocio_id, barbero_id, dia_semana, hora_inicio, hora_fin) VALUES (?, ?, 2, '10:00', '18:00')",
                negocio.getId(), leo.getId());

        // CHECK de bloqueo: inicio < fin. Barbero null = todo el negocio.
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(
                "INSERT INTO bloqueo (negocio_id, barbero_id, inicio, fin, motivo) VALUES (?, NULL, '2026-12-24 15:00:00', '2026-12-24 15:00:00', 'Igual')",
                negocio.getId()));
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(
                "INSERT INTO bloqueo (negocio_id, barbero_id, inicio, fin, motivo) VALUES (?, NULL, '2026-12-25 10:00:00', '2026-12-24 10:00:00', 'Invertido')",
                negocio.getId()));
        jdbcTemplate.update(
                "INSERT INTO bloqueo (negocio_id, barbero_id, inicio, fin, motivo) VALUES (?, ?, '2026-12-24 15:00:00', '2026-12-25 02:00:00', 'Feriado')",
                negocio.getId(), leo.getId());
        jdbcTemplate.update(
                "INSERT INTO bloqueo (negocio_id, barbero_id, inicio, fin, motivo) VALUES (?, NULL, '2026-12-31 15:00:00', '2027-01-01 05:00:00', 'Fin de año')",
                negocio.getId());
        assertEquals(2, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM bloqueo", Integer.class));

        // FK negocio RESTRICT: no se puede borrar un negocio con horario_negocio, horario_barbero o bloqueo.
        assertThrows(DataIntegrityViolationException.class, () -> negocioRepository.deleteById(negocio.getId()));
        assertEquals(1, negocioRepository.count());

        // ON DELETE CASCADE del barbero: borra su horario_barbero y sus bloqueos, pero no los del negocio.
        jdbcTemplate.update("DELETE FROM barbero WHERE id = ?", leo.getId());
        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM horario_barbero WHERE barbero_id = ?", Integer.class, leo.getId()));
        assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM bloqueo", Integer.class));
        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM bloqueo WHERE barbero_id IS NOT NULL", Integer.class));
        // El barbero Dani no tenía horario ni bloqueos: se puede borrar sin tocar nada más.
        jdbcTemplate.update("DELETE FROM barbero WHERE id = ?", dani.getId());
        assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM horario_negocio", Integer.class));

        // Antes de borrar el negocio hay que limpiar sus tablas hijas (RESTRICT).
        jdbcTemplate.update("DELETE FROM bloqueo");
        jdbcTemplate.update("DELETE FROM horario_barbero");
        jdbcTemplate.update("DELETE FROM horario_negocio");
        negocioRepository.deleteById(negocio.getId());
        assertEquals(0, negocioRepository.count());
    }

    @Test
    void seedDemoNoHaceNadaSiEstaDesactivado() {
        seeder(false).run(null);

        assertEquals(0, negocioRepository.count());
        assertEquals(0, usuarioRepository.count());
        assertEquals(0, servicioRepository.count());
        assertEquals(0, barberoRepository.count());
    }

    private List<String> nombresDeServiciosDe(Long barberoId) {
        return jdbcTemplate.queryForList(
                """
                SELECT s.nombre FROM servicio_barbero sb
                JOIN servicio s ON s.id = sb.servicio_id
                WHERE sb.barbero_id = ?
                ORDER BY s.nombre
                """,
                String.class,
                barberoId);
    }
}
