package pe.terandigital.barberia.bootstrap;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import pe.terandigital.barberia.model.HorarioBarbero;
import pe.terandigital.barberia.repository.HorarioBarberoRepository;
import pe.terandigital.barberia.model.HorarioNegocio;
import pe.terandigital.barberia.repository.HorarioNegocioRepository;
import pe.terandigital.barberia.util.TiempoNegocio;
import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.repository.BarberoRepository;
import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.repository.CitaRepository;
import pe.terandigital.barberia.model.EstadoCita;
import pe.terandigital.barberia.model.OrigenCita;
import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.repository.ClienteRepository;
import pe.terandigital.barberia.service.FidelidadBackfillService;
import pe.terandigital.barberia.service.TarjetaCredencialService;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.repository.NegocioRepository;
import pe.terandigital.barberia.model.Servicio;
import pe.terandigital.barberia.repository.ServicioRepository;
import pe.terandigital.barberia.model.RolUsuario;
import pe.terandigital.barberia.model.Usuario;
import pe.terandigital.barberia.repository.UsuarioRepository;

import pe.terandigital.barberia.config.AppProperties;
/**
 * Seed de demostración (se ejecuta solo con app.seed-demo=true). En dev y test queda
 * desactivado por defecto; en producción se activa de forma puntual con APP_SEED_DEMO=true.
 * Es idempotente: crea solo lo que falta (negocio, admin, servicios, barberos, asignaciones,
 * accesos demo de barberos, horario del negocio, horario de cada barbero, clientes demo y citas
 * demo de hoy) sin duplicar ni pisar contraseñas existentes. No crea bloqueos demo ni escribe
 * credenciales en los logs.
 */
@Component
@Order(10)
public class DemoDataSeeder implements ApplicationRunner {

    public static final String SLUG_DEMO = "brooklyn";
    public static final String CORREO_ADMIN_DEMO = "admin@brooklyn.pe";
    public static final String CONTRASENA_ADMIN_DEMO = "Brooklyn2026!";
    public static final String NOMBRE_ADMIN_DEMO = "Administrador Brooklyn";
    public static final String CONTRASENA_BARBERO_DEMO = "Barbero2026!";

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    private record SemillaServicio(
            String nombre, String descripcion, String precio, int duracionMin, int orden) {
    }

    private record SemillaBarbero(
            String nombre, String correo, int orden, List<String> servicios) {
    }

    private record SemillaTramo(int diaSemana, LocalTime horaInicio, LocalTime horaFin) {
    }

    private record SemillaCliente(String nombre, String telefono) {
    }

    private record SemillaCita(
            String barbero,
            String servicio,
            String cliente,
            LocalTime hora,
            EstadoCita estado,
            OrigenCita origen,
            boolean conAviso) {
    }

    /** Horario demo del local: lunes a sábado 10:00–21:00 y domingo 10:00–15:00 (7 tramos). */
    private static final List<SemillaTramo> HORARIO_DEMO = List.of(
            new SemillaTramo(1, LocalTime.of(10, 0), LocalTime.of(21, 0)),
            new SemillaTramo(2, LocalTime.of(10, 0), LocalTime.of(21, 0)),
            new SemillaTramo(3, LocalTime.of(10, 0), LocalTime.of(21, 0)),
            new SemillaTramo(4, LocalTime.of(10, 0), LocalTime.of(21, 0)),
            new SemillaTramo(5, LocalTime.of(10, 0), LocalTime.of(21, 0)),
            new SemillaTramo(6, LocalTime.of(10, 0), LocalTime.of(21, 0)),
            new SemillaTramo(7, LocalTime.of(10, 0), LocalTime.of(15, 0)));

    private static final List<SemillaServicio> SERVICIOS_DEMO = List.of(
            new SemillaServicio(
                    "Corte clásico",
                    "Tijera y máquina, lavado y peinado con acabado limpio.",
                    "25.00", 30, 1),
            new SemillaServicio(
                    "Corte + barba",
                    "Corte a tu medida y perfilado de barba con toalla caliente.",
                    "40.00", 50, 2),
            new SemillaServicio(
                    "Corte fade",
                    "Degradado limpio y definido, con líneas a navaja.",
                    "30.00", 40, 3),
            new SemillaServicio(
                    "Barba",
                    "Perfilado, afeitado y cuidado de barba con toalla caliente.",
                    "20.00", 25, 4),
            new SemillaServicio(
                    "Corte niño",
                    "Corte con paciencia para los más chicos de la casa (hasta 12 años).",
                    "20.00", 30, 5),
            new SemillaServicio(
                    "Cejas",
                    "Diseño y perfilado de cejas con navaja y pinza.",
                    "10.00", 15, 6));

    private static final List<SemillaBarbero> BARBEROS_DEMO = List.of(
            new SemillaBarbero(
                    "Leo",
                    "leo@brooklyn.pe",
                    1,
                    List.of("Corte clásico", "Corte + barba", "Corte fade", "Barba", "Cejas")),
            new SemillaBarbero(
                    "Dani",
                    "dani@brooklyn.pe",
                    2,
                    List.of("Corte clásico", "Corte fade", "Corte niño")),
            new SemillaBarbero(
                    "Santi",
                    "santi@brooklyn.pe",
                    3,
                    List.of("Corte + barba", "Barba", "Corte fade")));

    /** Clientes demo con teléfonos ficticios (+51900000xxx). */
    private static final List<SemillaCliente> CLIENTES_DEMO = List.of(
            new SemillaCliente("Juan P.", "+51900000001"),
            new SemillaCliente("Mario S.", "+51900000002"),
            new SemillaCliente("Diego M.", "+51900000003"),
            new SemillaCliente("Bruno C.", "+51900000004"),
            new SemillaCliente("Esteban R.", "+51900000005"),
            new SemillaCliente("Carlos V.", "+51900000006"),
            new SemillaCliente("Sofía L.", "+51900000007"));

    /**
     * Citas demo de hoy (8): caben entre 10:00 y 13:30, que el horario demo cubre incluso los
     * domingos (10:00–15:00). Sin solapes por barbero; incluyen a Leo, Dani y Santi, dos
     * completadas, una en atención, una con aviso "aún no llega" y el resto confirmadas.
     */
    private static final List<SemillaCita> CITAS_DEMO = List.of(
            new SemillaCita("Leo", "Corte clásico", "Juan P.", LocalTime.of(10, 0),
                    EstadoCita.COMPLETADA, OrigenCita.ADMIN, false),
            new SemillaCita("Leo", "Corte + barba", "Mario S.", LocalTime.of(10, 30),
                    EstadoCita.CONFIRMADA, OrigenCita.ADMIN, true),
            new SemillaCita("Leo", "Corte fade", "Diego M.", LocalTime.of(12, 0),
                    EstadoCita.CONFIRMADA, OrigenCita.PUBLICA, false),
            new SemillaCita("Dani", "Corte clásico", "Bruno C.", LocalTime.of(10, 30),
                    EstadoCita.COMPLETADA, OrigenCita.ADMIN, false),
            new SemillaCita("Dani", "Corte fade", "Esteban R.", LocalTime.of(11, 30),
                    EstadoCita.EN_ATENCION, OrigenCita.ADMIN, false),
            new SemillaCita("Dani", "Corte niño", "Carlos V.", LocalTime.of(13, 0),
                    EstadoCita.CONFIRMADA, OrigenCita.ADMIN, false),
            new SemillaCita("Santi", "Corte + barba", "Sofía L.", LocalTime.of(11, 0),
                    EstadoCita.CONFIRMADA, OrigenCita.ADMIN, false),
            new SemillaCita("Santi", "Barba", "Juan P.", LocalTime.of(12, 30),
                    EstadoCita.CONFIRMADA, OrigenCita.ADMIN, false));

    private final NegocioRepository negocioRepository;
    private final UsuarioRepository usuarioRepository;
    private final ServicioRepository servicioRepository;
    private final BarberoRepository barberoRepository;
    private final HorarioNegocioRepository horarioNegocioRepository;
    private final HorarioBarberoRepository horarioBarberoRepository;
    private final ClienteRepository clienteRepository;
    private final CitaRepository citaRepository;
    private final TarjetaCredencialService tarjetaCredencialService;
    private final FidelidadBackfillService fidelidadBackfillService;
    private final PasswordEncoder passwordEncoder;
    private final AppProperties propiedades;
    private final Clock reloj;

    public DemoDataSeeder(
            NegocioRepository negocioRepository,
            UsuarioRepository usuarioRepository,
            ServicioRepository servicioRepository,
            BarberoRepository barberoRepository,
            HorarioNegocioRepository horarioNegocioRepository,
            HorarioBarberoRepository horarioBarberoRepository,
            ClienteRepository clienteRepository,
            CitaRepository citaRepository,
            TarjetaCredencialService tarjetaCredencialService,
            FidelidadBackfillService fidelidadBackfillService,
            PasswordEncoder passwordEncoder,
            AppProperties propiedades,
            Clock reloj) {
        this.negocioRepository = negocioRepository;
        this.usuarioRepository = usuarioRepository;
        this.servicioRepository = servicioRepository;
        this.barberoRepository = barberoRepository;
        this.horarioNegocioRepository = horarioNegocioRepository;
        this.horarioBarberoRepository = horarioBarberoRepository;
        this.clienteRepository = clienteRepository;
        this.citaRepository = citaRepository;
        this.tarjetaCredencialService = tarjetaCredencialService;
        this.fidelidadBackfillService = fidelidadBackfillService;
        this.passwordEncoder = passwordEncoder;
        this.propiedades = propiedades;
        this.reloj = reloj;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!propiedades.seedDemo()) {
            return;
        }

        Negocio negocio = negocioRepository.findBySlug(SLUG_DEMO).orElseGet(this::crearNegocioDemo);

        // Horario del local: si está vacío, se crea el horario demo (Lun–Sáb 10–21, Dom 10–15).
        List<HorarioNegocio> horarioNegocio = horarioNegocioRepository
                .findByNegocioIdOrderByDiaSemanaAscHoraInicioAscIdAsc(negocio.getId());
        if (horarioNegocio.isEmpty()) {
            List<HorarioNegocio> nuevos = new ArrayList<>(HORARIO_DEMO.size());
            for (SemillaTramo tramo : HORARIO_DEMO) {
                nuevos.add(new HorarioNegocio(
                        negocio, tramo.diaSemana(), tramo.horaInicio(), tramo.horaFin()));
            }
            horarioNegocio = horarioNegocioRepository.saveAllAndFlush(nuevos);
            log.info("Seed demo: horario del negocio creado ({} tramos)", horarioNegocio.size());
        }

        if (!usuarioRepository.existsByNegocioIdAndCorreo(negocio.getId(), CORREO_ADMIN_DEMO)) {
            Usuario admin = new Usuario(
                    negocio,
                    CORREO_ADMIN_DEMO,
                    passwordEncoder.encode(CONTRASENA_ADMIN_DEMO),
                    NOMBRE_ADMIN_DEMO,
                    RolUsuario.DUENO);
            usuarioRepository.save(admin);
            log.info("Seed demo: administrador creado para el negocio '{}'", negocio.getSlug());
        }

        Map<String, Servicio> servicios = new LinkedHashMap<>();
        for (Servicio existente : servicioRepository.findByNegocioIdOrderByOrdenAscNombreAscIdAsc(negocio.getId())) {
            servicios.putIfAbsent(existente.getNombre(), existente);
        }
        for (SemillaServicio semilla : SERVICIOS_DEMO) {
            if (servicios.containsKey(semilla.nombre())) {
                continue;
            }
            Servicio nuevo = new Servicio(
                    negocio,
                    semilla.nombre(),
                    semilla.descripcion(),
                    new BigDecimal(semilla.precio()),
                    semilla.duracionMin(),
                    null,
                    null,
                    true,
                    semilla.orden());
            Servicio guardado = servicioRepository.saveAndFlush(nuevo);
            servicios.put(semilla.nombre(), guardado);
            log.info("Seed demo: servicio '{}' creado", semilla.nombre());
        }

        Map<String, Barbero> barberos = new LinkedHashMap<>();
        for (Barbero existente : barberoRepository.findByNegocioIdOrderByOrdenAscNombreAscIdAsc(negocio.getId())) {
            barberos.putIfAbsent(existente.getNombre(), existente);
        }
        for (SemillaBarbero semilla : BARBEROS_DEMO) {
            Barbero barbero = barberos.get(semilla.nombre());
            if (barbero == null) {
                Barbero nuevo = new Barbero(negocio, semilla.nombre(), null, true, semilla.orden());
                barbero = barberoRepository.saveAndFlush(nuevo);
                barberos.put(semilla.nombre(), barbero);
                log.info("Seed demo: barbero '{}' creado", semilla.nombre());
            }

            // Cada barbero demo arranca con el horario del negocio si todavía no tiene el suyo.
            boolean sinHorario = horarioBarberoRepository
                    .findByNegocioIdAndBarberoIdOrderByDiaSemanaAscHoraInicioAscIdAsc(
                            negocio.getId(), barbero.getId())
                    .isEmpty();
            if (sinHorario && !horarioNegocio.isEmpty()) {
                List<HorarioBarbero> copia = new ArrayList<>(horarioNegocio.size());
                for (HorarioNegocio tramo : horarioNegocio) {
                    copia.add(new HorarioBarbero(
                            negocio, barbero, tramo.getDiaSemana(), tramo.getHoraInicio(), tramo.getHoraFin()));
                }
                horarioBarberoRepository.saveAllAndFlush(copia);
                log.info("Seed demo: horario del barbero '{}' copiado del negocio ({} tramos)",
                        semilla.nombre(), copia.size());
            }

            for (String nombreServicio : semilla.servicios()) {
                Servicio servicio = servicios.get(nombreServicio);
                servicioRepository.insertarVinculoSiFalta(servicio.getId(), barbero.getId());
            }

            boolean correoOcupado = usuarioRepository.existsByNegocioIdAndCorreo(negocio.getId(), semilla.correo());
            boolean barberoConAcceso = usuarioRepository.findByBarberoId(barbero.getId()).isPresent();
            if (!correoOcupado && !barberoConAcceso) {
                Usuario acceso = new Usuario(
                        negocio,
                        semilla.correo(),
                        passwordEncoder.encode(CONTRASENA_BARBERO_DEMO),
                        semilla.nombre(),
                        RolUsuario.BARBERO);
                acceso.setBarbero(barbero);
                usuarioRepository.save(acceso);
                log.info("Seed demo: acceso del barbero '{}' creado", semilla.nombre());
            }
        }

        // Clientes y citas demo: solo si el negocio todavía no tiene ni clientes ni citas.
        if (clienteRepository.countByNegocioId(negocio.getId()) == 0
                && citaRepository.countByNegocioId(negocio.getId()) == 0) {
            sembrarClientesYCitasDemo(negocio, servicios, barberos, horarioNegocio);
        }

        // Configuración de fidelidad, tarjetas de clientes existentes y SELLO_CITA históricos.
        fidelidadBackfillService.ejecutarBackfill();
    }

    private void sembrarClientesYCitasDemo(
            Negocio negocio,
            Map<String, Servicio> servicios,
            Map<String, Barbero> barberos,
            List<HorarioNegocio> horarioNegocio) {
        ZoneId zona = TiempoNegocio.zona(negocio.getZonaHoraria());
        Instant ahora = reloj.instant();
        LocalDateTime ahoraLocal = TiempoNegocio.aLocal(ahora, zona);
        LocalDate fechaDemo = buscarFechaDemo(ahoraLocal.toLocalDate(), horarioNegocio);
        if (fechaDemo == null) {
            log.info("Seed demo: sin día con horario de 10:00 a 13:30 en los próximos 7 días; no se crean citas demo");
            return;
        }

        List<Cliente> clientesNuevos = new ArrayList<>(CLIENTES_DEMO.size());
        for (SemillaCliente semilla : CLIENTES_DEMO) {
            Cliente cliente = new Cliente(negocio, semilla.telefono(), semilla.nombre(), null);
            tarjetaCredencialService.asignar(cliente);
            clientesNuevos.add(cliente);
        }
        List<Cliente> clientesGuardados = clienteRepository.saveAllAndFlush(clientesNuevos);
        Map<String, Cliente> clientes = new LinkedHashMap<>();
        for (Cliente cliente : clientesGuardados) {
            clientes.put(cliente.getNombre(), cliente);
        }

        List<Cita> citas = new ArrayList<>(CITAS_DEMO.size());
        for (SemillaCita semilla : CITAS_DEMO) {
            Barbero barbero = barberos.get(semilla.barbero());
            Servicio servicio = servicios.get(semilla.servicio());
            Cliente cliente = clientes.get(semilla.cliente());
            if (barbero == null || servicio == null || cliente == null) {
                continue;
            }
            LocalDateTime inicioLocal = LocalDateTime.of(fechaDemo, semilla.hora());
            LocalDateTime finLocal = inicioLocal.plusMinutes(servicio.getDuracionMin());
            Instant inicioUtc = TiempoNegocio.aUtc(inicioLocal, zona);
            Instant finUtc = TiempoNegocio.aUtc(finLocal, zona);
            Cita cita = new Cita(
                    negocio,
                    cliente,
                    barbero,
                    servicio,
                    inicioUtc,
                    finUtc,
                    semilla.estado(),
                    semilla.origen(),
                    servicio.getNombre(),
                    servicio.getPrecio(),
                    servicio.getDuracionMin(),
                    ahora);
            if (semilla.estado() == EstadoCita.COMPLETADA) {
                cita.setCompletadoEn(finUtc);
            } else if (semilla.estado() == EstadoCita.EN_ATENCION) {
                cita.setInicioAtencionEn(inicioUtc.plusSeconds(120));
            }
            if (semilla.conAviso()) {
                cita.setAvisoNoLlegaEn(TiempoNegocio.aUtc(inicioLocal.minusMinutes(5), zona));
            }
            citas.add(cita);
        }
        if (!citas.isEmpty()) {
            citaRepository.saveAllAndFlush(citas);
            log.info("Seed demo: {} clientes y {} citas demo creados para el {}",
                    clientesGuardados.size(), citas.size(), fechaDemo);
        }
    }

    /**
     * Busca desde hoy hasta 7 días después un día en el que el horario del negocio cubra al menos
     * de 10:00 a 14:00 (las citas demo van de 10:00 a 13:30). Devuelve null si no hay ninguno.
     */
    private static LocalDate buscarFechaDemo(LocalDate hoy, List<HorarioNegocio> horarioNegocio) {
        LocalTime minimoRequerido = LocalTime.of(10, 0);
        LocalTime maximoRequerido = LocalTime.of(14, 0);
        for (int i = 0; i < 7; i++) {
            LocalDate fecha = hoy.plusDays(i);
            int diaIso = fecha.getDayOfWeek().getValue();
            boolean cubre = false;
            for (HorarioNegocio tramo : horarioNegocio) {
                if (tramo.getDiaSemana() == diaIso
                        && !tramo.getHoraInicio().isAfter(minimoRequerido)
                        && !tramo.getHoraFin().isBefore(maximoRequerido)) {
                    cubre = true;
                    break;
                }
            }
            if (cubre) {
                return fecha;
            }
        }
        return null;
    }

    private Negocio crearNegocioDemo() {
        Negocio negocio = new Negocio(
                SLUG_DEMO,
                "Brooklyn Barbería 2.0",
                "Jr. Castilla 893, Magdalena del Mar, Lima",
                "+51912559429",
                "#C8FF3D");
        negocio.setEmailContacto("hola@brooklyn.pe");
        negocio.setInstagramUrl("https://www.instagram.com/brooklynbarberia2.0/");
        negocio.setLogoUrl(null);
        negocio.setZonaHoraria("America/Lima");
        negocio.setMoneda("PEN");
        Negocio guardado = negocioRepository.save(negocio);
        log.info("Seed demo: negocio '{}' creado", guardado.getSlug());
        return guardado;
    }
}
