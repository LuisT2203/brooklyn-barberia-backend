package pe.terandigital.barberia.soporte;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import pe.terandigital.barberia.repository.BloqueoRepository;
import pe.terandigital.barberia.repository.HorarioBarberoRepository;
import pe.terandigital.barberia.repository.HorarioNegocioRepository;
import pe.terandigital.barberia.util.TiempoNegocio;
import pe.terandigital.barberia.repository.AuditoriaRepository;
import pe.terandigital.barberia.service.IntentosLoginService;
import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.repository.BarberoRepository;
import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.repository.CitaRepository;
import pe.terandigital.barberia.model.EstadoCita;
import pe.terandigital.barberia.model.OrigenCita;
import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.repository.ClienteRepository;
import pe.terandigital.barberia.validation.TelefonoPeru;
import pe.terandigital.barberia.repository.EventoSelloRepository;
import pe.terandigital.barberia.repository.TarjetaFidelidadRepository;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.repository.NegocioRepository;
import pe.terandigital.barberia.service.LimiteUsoService;
import pe.terandigital.barberia.model.Servicio;
import pe.terandigital.barberia.repository.ServicioRepository;
import pe.terandigital.barberia.model.RolUsuario;
import pe.terandigital.barberia.model.Usuario;
import pe.terandigital.barberia.repository.UsuarioRepository;

import pe.terandigital.barberia.model.HorarioBarbero;
import pe.terandigital.barberia.model.HorarioNegocio;
/**
 * Base para pruebas de integración contra MySQL real (barberia_test).
 * Antes de limpiar verifica el catálogo activo para no tocar nunca la base de desarrollo.
 */
@ActiveProfiles("test")
public abstract class BaseIntegracionTest {

    public static final String BASE_DE_PRUEBAS = "barberia_test";

    @Autowired
    protected DataSource dataSource;

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @Autowired
    protected NegocioRepository negocioRepository;

    @Autowired
    protected UsuarioRepository usuarioRepository;

    @Autowired
    protected BarberoRepository barberoRepository;

    @Autowired
    protected ServicioRepository servicioRepository;

    @Autowired
    protected HorarioNegocioRepository horarioNegocioRepository;

    @Autowired
    protected HorarioBarberoRepository horarioBarberoRepository;

    @Autowired
    protected BloqueoRepository bloqueoRepository;

    @Autowired
    protected ClienteRepository clienteRepository;

    @Autowired
    protected CitaRepository citaRepository;

    @Autowired
    protected AuditoriaRepository auditoriaRepository;

    @Autowired
    protected TarjetaFidelidadRepository tarjetaFidelidadRepository;

    @Autowired
    protected EventoSelloRepository eventoRepository;

    @Autowired
    protected PasswordEncoder passwordEncoder;

    @Autowired
    protected IntentosLoginService intentosLoginService;

    @Autowired
    protected LimiteUsoService limiteUsoService;

    @Autowired(required = false)
    protected ProveedorWhatsAppFalso whatsappFalso;

    @BeforeEach
    void verificarBaseYLimpiar() throws SQLException {
        try (Connection conexion = dataSource.getConnection()) {
            String catalogo = conexion.getCatalog();
            if (!BASE_DE_PRUEBAS.equals(catalogo)) {
                throw new IllegalStateException(
                        "Seguridad de pruebas: la base debe ser '" + BASE_DE_PRUEBAS + "' y fue '" + catalogo + "'");
            }
        }
        limpiarDatosDePrueba();
        intentosLoginService.limpiarTodo();
        limiteUsoService.reiniciar();
        if (whatsappFalso != null) {
            whatsappFalso.limpiar();
        }
    }

    @AfterEach
    void limpiarAlTerminar() {
        limpiarDatosDePrueba();
        intentosLoginService.limpiarTodo();
        limiteUsoService.reiniciar();
        if (whatsappFalso != null) {
            whatsappFalso.limpiar();
        }
    }

    protected void limpiarDatosDePrueba() {
        jdbcTemplate.update("DELETE FROM notificacion");
        jdbcTemplate.update("DELETE FROM codigo_whatsapp");
        jdbcTemplate.update("DELETE FROM evento_whatsapp");
        jdbcTemplate.update("DELETE FROM pantalla");
        jdbcTemplate.update("DELETE FROM auditoria");
        jdbcTemplate.update("DELETE FROM evento_sello");
        jdbcTemplate.update("DELETE FROM tarjeta_fidelidad");
        jdbcTemplate.update("DELETE FROM cita");
        jdbcTemplate.update("DELETE FROM cliente");
        jdbcTemplate.update("DELETE FROM bloqueo");
        jdbcTemplate.update("DELETE FROM horario_barbero");
        jdbcTemplate.update("DELETE FROM horario_negocio");
        jdbcTemplate.update("DELETE FROM servicio_barbero");
        jdbcTemplate.update("DELETE FROM usuario");
        jdbcTemplate.update("DELETE FROM barbero");
        jdbcTemplate.update("DELETE FROM servicio");
        jdbcTemplate.update("DELETE FROM negocio");
    }

    protected Negocio guardarNegocio(String slug, String nombre) {
        Negocio negocio = new Negocio(
                slug,
                nombre,
                "Jr. Castilla 893, Magdalena del Mar, Lima",
                "+51912559429",
                "#C8FF3D");
        return negocioRepository.save(negocio);
    }

    protected Usuario guardarAdmin(
            Negocio negocio, String correo, String contrasena, String nombre, RolUsuario rol, boolean activo) {
        Usuario usuario = new Usuario(negocio, correo, passwordEncoder.encode(contrasena), nombre, rol);
        usuario.setActivo(activo);
        return usuarioRepository.save(usuario);
    }

    protected Usuario guardarAdminDemo(Negocio negocio) {
        return guardarAdmin(
                negocio,
                "admin@brooklyn.pe",
                "Brooklyn2026!",
                "Administrador Brooklyn",
                RolUsuario.DUENO,
                true);
    }

    protected Barbero guardarBarbero(Negocio negocio, String nombre) {
        return guardarBarbero(negocio, nombre, true, 0);
    }

    protected Barbero guardarBarbero(Negocio negocio, String nombre, boolean activo, int orden) {
        return barberoRepository.save(new Barbero(negocio, nombre, null, activo, orden));
    }

    /** Crea un usuario BARBERO vinculado a un barbero del mismo negocio. */
    protected Usuario guardarUsuarioBarbero(
            Negocio negocio, Barbero barbero, String correo, String contrasena, boolean activo) {
        Usuario usuario = new Usuario(
                negocio, correo, passwordEncoder.encode(contrasena), barbero.getNombre(), RolUsuario.BARBERO);
        usuario.setBarbero(barbero);
        usuario.setActivo(activo);
        return usuarioRepository.save(usuario);
    }

    protected Servicio guardarServicio(
            Negocio negocio, String nombre, String precio, int duracionMin, int orden, boolean activo) {
        return servicioRepository.save(new Servicio(
                negocio,
                nombre,
                "Descripción de " + nombre,
                new BigDecimal(precio),
                duracionMin,
                null,
                null,
                activo,
                orden));
    }

    protected void asignarDirecto(Long servicioId, Long barberoId) {
        jdbcTemplate.update(
                "INSERT INTO servicio_barbero (servicio_id, barbero_id) VALUES (?, ?)", servicioId, barberoId);
    }

    /** Horario demo Lun–Sáb 10:00–21:00 y Dom 10:00–15:00 para el negocio y los barberos dados. */
    protected void guardarHorarioSemanalDemo(Negocio negocio, Barbero... barberos) {
        for (int dia = 1; dia <= 7; dia++) {
            java.time.LocalTime inicio = java.time.LocalTime.of(10, 0);
            java.time.LocalTime fin = dia == 7 ? java.time.LocalTime.of(15, 0) : java.time.LocalTime.of(21, 0);
            horarioNegocioRepository.save(new pe.terandigital.barberia.model.HorarioNegocio(negocio, dia, inicio, fin));
            for (Barbero barbero : barberos) {
                horarioBarberoRepository.save(new pe.terandigital.barberia.model.HorarioBarbero(
                        negocio, barbero, dia, inicio, fin));
            }
        }
    }

    protected Cliente guardarCliente(Negocio negocio, String nombre, String telefono) {
        return clienteRepository.save(new Cliente(negocio, TelefonoPeru.normalizar(telefono), nombre, null));
    }

    protected Cita guardarCita(
            Negocio negocio,
            Cliente cliente,
            Barbero barbero,
            Servicio servicio,
            LocalDateTime inicioLocal,
            EstadoCita estado) {
        ZoneId zona = TiempoNegocio.zona(negocio.getZonaHoraria());
        Instant inicio = TiempoNegocio.aUtc(inicioLocal, zona);
        Instant fin = inicio.plusSeconds(servicio.getDuracionMin() * 60L);
        Cita cita = new Cita(
                negocio,
                cliente,
                barbero,
                servicio,
                inicio,
                fin,
                estado,
                OrigenCita.ADMIN,
                servicio.getNombre(),
                servicio.getPrecio(),
                servicio.getDuracionMin(),
                Instant.now());
        return citaRepository.save(cita);
    }

    protected List<Long> barberosDeServicioEnBd(Long servicioId) {
        return jdbcTemplate.queryForList(
                "SELECT barbero_id FROM servicio_barbero WHERE servicio_id = ? ORDER BY barbero_id",
                Long.class,
                servicioId);
    }

    protected List<Long> serviciosDeBarberoEnBd(Long barberoId) {
        return jdbcTemplate.queryForList(
                "SELECT servicio_id FROM servicio_barbero WHERE barbero_id = ? ORDER BY servicio_id",
                Long.class,
                barberoId);
    }
}
