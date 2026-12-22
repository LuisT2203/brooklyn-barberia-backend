package pe.terandigital.barberia.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import pe.terandigital.barberia.util.TiempoNegocio;
import pe.terandigital.barberia.security.UsuarioPrincipal;
import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.repository.BarberoRepository;
import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.repository.ClienteRepository;
import pe.terandigital.barberia.exception.ConflictoConCodigoException;
import pe.terandigital.barberia.exception.RecursoNoEncontradoException;
import pe.terandigital.barberia.exception.SolicitudInvalidaException;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.model.Servicio;
import pe.terandigital.barberia.repository.ServicioRepository;
import pe.terandigital.barberia.model.Usuario;

import pe.terandigital.barberia.dto.ActorSelloDto;
import pe.terandigital.barberia.dto.AjusteSellosRequest;
import pe.terandigital.barberia.dto.BuscarTarjetaRequest;
import pe.terandigital.barberia.dto.CanjearRequest;
import pe.terandigital.barberia.dto.EventoSelloDto;
import pe.terandigital.barberia.dto.RegistrarVisitaRequest;
import pe.terandigital.barberia.dto.RotarTarjetaResponse;
import pe.terandigital.barberia.dto.SelloOperacionResponse;
import pe.terandigital.barberia.dto.SellosClienteResponse;
import pe.terandigital.barberia.dto.ServicioBarberoDto;
import pe.terandigital.barberia.dto.TarjetaBuscadaAdminResponse;
import pe.terandigital.barberia.dto.TarjetaBuscadaBarberoResponse;
import pe.terandigital.barberia.dto.TarjetaCredenciales;
import pe.terandigital.barberia.dto.VisitaBarberoRequest;
import pe.terandigital.barberia.model.EventoSello;
import pe.terandigital.barberia.model.TarjetaFidelidad;
import pe.terandigital.barberia.model.TipoEventoSello;
import pe.terandigital.barberia.repository.EventoSelloRepository;
/**
 * Operaciones sobre sellos de fidelidad (RN-09, RF-FI-02/03/05):
 * <ul>
 *   <li>Saldo = SUM(delta) de evento_sello; los eventos nunca se editan ni se borran.</li>
 *   <li>Finalizar una cita crea SELLO_CITA (+1, único por cita_id) con el usuario que finaliza
 *       como actor, dentro de la misma transacción de la cita.</li>
 *   <li>Visitas sin cita (dueño o barbero) crean VISITA_LOCAL (+1) con clave de idempotencia
 *       obligatoria: repetir la misma clave para el mismo cliente devuelve el evento existente
 *       sin duplicar; reutilizarla para otro cliente responde 409.</li>
 *   <li>Ajustes manuales (+/-N con motivo) y canje (-sellos_requeridos) son solo del dueño y
 *       bloquean la fila del cliente con SELECT ... FOR UPDATE en READ_COMMITTED para que dos
 *       canjes simultáneos con saldo justo den un éxito y un 409 PREMIO_NO_DISPONIBLE.</li>
 *   <li>Toda escritura deja auditoría en la misma transacción; los tokens/códigos nunca se
 *       guardan en auditoría ni se registran en logs.</li>
 * </ul>
 */
@Service
public class SelloService {

    public static final int MAX_AJUSTE = 100;
    public static final int MAX_MOTIVO = 200;
    public static final int MIN_MOTIVO = 3;
    public static final int MIN_CLAVE = 8;
    public static final int MAX_CLAVE = 64;
    public static final String MENSAJE_TARJETA_NO_ENCONTRADA = "Tarjeta no encontrada";
    public static final String MENSAJE_FIDELIDAD_INACTIVA = "El programa de fidelidad está inactivo";

    private static final String SQL_INSERTAR_EVENTO = """
            INSERT IGNORE INTO evento_sello
                (negocio_id, cliente_id, cita_id, tipo, delta, motivo, servicio_id, barbero_id,
                 usuario_id, clave_idempotencia, creado_en)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

    /** Resumen de saldo/premio de la tarjeta de un cliente. */
    public record ResumenTarjeta(
            int sellosActuales,
            int sellosRequeridos,
            String premio,
            boolean premioListo,
            boolean programaActivo,
            String tarjetaNombre) {
    }

    private final FidelidadService fidelidadService;
    private final ClienteRepository clienteRepository;
    private final ServicioRepository servicioRepository;
    private final BarberoRepository barberoRepository;
    private final EventoSelloRepository eventoRepository;
    private final TarjetaCredencialService credencialService;
    private final AuditoriaService auditoriaService;
    private final UsuarioActualService usuarioActual;
    private final JdbcTemplate jdbcTemplate;
    private final Clock reloj;

    public SelloService(
            FidelidadService fidelidadService,
            ClienteRepository clienteRepository,
            ServicioRepository servicioRepository,
            BarberoRepository barberoRepository,
            EventoSelloRepository eventoRepository,
            TarjetaCredencialService credencialService,
            AuditoriaService auditoriaService,
            UsuarioActualService usuarioActual,
            JdbcTemplate jdbcTemplate,
            Clock reloj) {
        this.fidelidadService = fidelidadService;
        this.clienteRepository = clienteRepository;
        this.servicioRepository = servicioRepository;
        this.barberoRepository = barberoRepository;
        this.eventoRepository = eventoRepository;
        this.credencialService = credencialService;
        this.auditoriaService = auditoriaService;
        this.usuarioActual = usuarioActual;
        this.jdbcTemplate = jdbcTemplate;
        this.reloj = reloj;
    }

    // ------------------------------------------------------------------ Consultas

    @Transactional(readOnly = true)
    public ResumenTarjeta resumenTarjeta(Long negocioId, Long clienteId) {
        FidelidadService.ConfiguracionVigente config = fidelidadService.configuracionVigente(negocioId);
        int saldo = saldoDeCliente(clienteId);
        return new ResumenTarjeta(
                saldo,
                config.sellosRequeridos(),
                config.premio(),
                saldo >= config.sellosRequeridos(),
                config.activa(),
                config.nombre());
    }

    @Transactional(readOnly = true)
    public SellosClienteResponse historial(UsuarioPrincipal principal, Long clienteId) {
        Usuario usuario = usuarioActual.cargarActivo(principal);
        Negocio negocio = usuario.getNegocio();
        Long negocioId = negocio.getId();
        Cliente cliente = clienteRepository.findByIdAndNegocioId(clienteId, negocioId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Cliente no encontrado"));
        FidelidadService.ConfiguracionVigente config = fidelidadService.configuracionVigente(negocioId);
        int saldo = saldoDeCliente(cliente.getId());
        ZoneId zona = TiempoNegocio.zona(negocio.getZonaHoraria());
        List<EventoSelloDto> eventos = eventoRepository.historialDeCliente(negocioId, cliente.getId()).stream()
                .map(evento -> EventoSelloDto.desde(evento, zona))
                .toList();
        return new SellosClienteResponse(
                cliente.getId(),
                saldo,
                config.sellosRequeridos(),
                config.premio(),
                saldo >= config.sellosRequeridos(),
                config.activa(),
                eventos);
    }

    // ------------------------------------------------------------------ Sello por cita

    /**
     * Crea el SELLO_CITA (+1) al finalizar una cita, en la misma transacción de la cita
     * (Propagation.MANDATORY). Si el programa está inactivo no suma; si la cita ya tiene sello
     * (o dos transacciones compiten) el INSERT IGNORE + UNIQUE(cita_id) evita duplicados.
     *
     * @return id del evento creado, o {@code null} si no se creó (inactivo o ya existente).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Long registrarSelloPorCita(
            Negocio negocio, Cliente cliente, Cita cita, Usuario actor, Instant ahora) {
        FidelidadService.ConfiguracionVigente config = fidelidadService.configuracionVigente(negocio.getId());
        if (!config.activa()) {
            return null;
        }
        Long servicioId = cita.getServicio() == null ? null : cita.getServicio().getId();
        Long barberoId = cita.getBarbero() == null ? null : cita.getBarbero().getId();
        int filas = insertarEventoIgnorandoDuplicado(
                negocio.getId(),
                cliente.getId(),
                cita.getId(),
                TipoEventoSello.SELLO_CITA,
                1,
                null,
                servicioId,
                barberoId,
                actor.getId(),
                null,
                ahora);
        if (filas == 0) {
            return null;
        }
        Long eventoId = ultimoIdInsertado();
        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("eventoId", eventoId);
        datos.put("citaId", cita.getId());
        datos.put("clienteId", cliente.getId());
        datos.put("delta", 1);
        datos.put("servicioId", servicioId);
        datos.put("barberoId", barberoId);
        auditoriaService.registrar(
                negocio.getId(), actor.getId(), "sello.otorgar_cita", "evento_sello", eventoId, datos);
        return eventoId;
    }

    // ------------------------------------------------------------------ Visitas

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public SelloOperacionResponse registrarVisitaAdmin(
            UsuarioPrincipal principal, Long clienteId, RegistrarVisitaRequest solicitud) {
        Usuario actor = usuarioActual.cargarActivo(principal);
        Long servicioId = solicitud == null ? null : solicitud.servicioId();
        Long barberoId = solicitud == null ? null : solicitud.barberoId();
        String clave = solicitud == null ? null : solicitud.claveIdempotencia();
        return registrarVisita(actor, clienteId, servicioId, barberoId, clave);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public SelloOperacionResponse registrarVisitaBarbero(
            UsuarioPrincipal principal, Long clienteId, VisitaBarberoRequest solicitud) {
        Usuario actor = usuarioActual.cargarBarberoActivo(principal);
        Long servicioId = solicitud == null ? null : solicitud.servicioId();
        String clave = solicitud == null ? null : solicitud.claveIdempotencia();
        // El barbero sale siempre de la sesión; nunca de un parámetro del body.
        Long barberoId = actor.getBarbero().getId();
        return registrarVisita(actor, clienteId, servicioId, barberoId, clave);
    }

    private SelloOperacionResponse registrarVisita(
            Usuario actor, Long clienteId, Long servicioId, Long barberoId, String claveSolicitada) {
        String clave = normalizarClave(claveSolicitada);
        Negocio negocio = actor.getNegocio();
        Long negocioId = negocio.getId();

        // Bloquea la fila del cliente: serializa visitas concurrentes del mismo cliente y hace
        // visible el evento ya confirmado antes de decidir si es replay idempotente.
        Cliente cliente = clienteRepository.buscarPorIdParaActualizar(clienteId, negocioId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Cliente no encontrado"));

        var existente = eventoRepository.buscarPorClaveConDetalle(clave);
        if (existente.isPresent()) {
            return respuestaReplay(existente.get(), cliente.getId(), negocioId);
        }

        TarjetaFidelidad configEntidad = fidelidadService.configDeNegocio(negocioId);
        FidelidadService.ConfiguracionVigente config = FidelidadService.ConfiguracionVigente.desde(configEntidad);
        if (!config.activa()) {
            throw new ConflictoConCodigoException("FIDELIDAD_INACTIVA", MENSAJE_FIDELIDAD_INACTIVA);
        }
        if (servicioId != null) {
            cargarServicioActivo(negocioId, servicioId);
        }
        if (barberoId != null) {
            cargarBarberoActivo(negocioId, barberoId);
        }

        Instant ahora = ahora();
        int filas = insertarEventoIgnorandoDuplicado(
                negocioId,
                cliente.getId(),
                null,
                TipoEventoSello.VISITA_LOCAL,
                1,
                null,
                servicioId,
                barberoId,
                actor.getId(),
                clave,
                ahora);
        if (filas == 0) {
            // Carrera con la misma clave para otro cliente: el INSERT IGNORE no insertó.
            EventoSello concurrente = eventoRepository.buscarPorClaveConDetalle(clave)
                    .orElseThrow(() -> claveReutilizada());
            return respuestaReplay(concurrente, cliente.getId(), negocioId);
        }
        Long eventoId = ultimoIdInsertado();

        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("eventoId", eventoId);
        datos.put("clienteId", cliente.getId());
        datos.put("delta", 1);
        if (servicioId != null) {
            datos.put("servicioId", servicioId);
        }
        if (barberoId != null) {
            datos.put("barberoId", barberoId);
        }
        auditoriaService.registrar(
                negocioId, actor.getId(), "sello.registrar_visita", "evento_sello", eventoId, datos);

        int saldo = saldoDeCliente(cliente.getId());
        return new SelloOperacionResponse(
                eventoId,
                TipoEventoSello.VISITA_LOCAL.name(),
                1,
                saldo,
                config.sellosRequeridos(),
                config.premio(),
                saldo >= config.sellosRequeridos(),
                config.activa(),
                ActorSelloDto.desde(actor),
                false);
    }

    private SelloOperacionResponse respuestaReplay(EventoSello evento, Long clienteId, Long negocioId) {
        if (!evento.getCliente().getId().equals(clienteId) || !evento.getNegocio().getId().equals(negocioId)) {
            throw claveReutilizada();
        }
        FidelidadService.ConfiguracionVigente config = fidelidadService.configuracionVigente(negocioId);
        int saldo = saldoDeCliente(clienteId);
        return new SelloOperacionResponse(
                evento.getId(),
                evento.getTipo().name(),
                evento.getDelta(),
                saldo,
                config.sellosRequeridos(),
                config.premio(),
                saldo >= config.sellosRequeridos(),
                config.activa(),
                ActorSelloDto.desde(evento.getUsuario()),
                true);
    }

    private static ConflictoConCodigoException claveReutilizada() {
        return new ConflictoConCodigoException(
                "CLAVE_IDEMPOTENCIA_REUTILIZADA",
                "La clave de idempotencia ya fue usada para otro cliente");
    }

    // ------------------------------------------------------------------ Ajustes y canje

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public SelloOperacionResponse ajustar(
            UsuarioPrincipal principal, Long clienteId, AjusteSellosRequest solicitud) {
        Usuario actor = usuarioActual.cargarActivo(principal);
        if (solicitud == null || solicitud.delta() == null) {
            throw new SolicitudInvalidaException("El delta del ajuste es obligatorio");
        }
        int delta = solicitud.delta();
        if (delta == 0) {
            throw new SolicitudInvalidaException("El ajuste debe ser distinto de 0");
        }
        if (delta < -MAX_AJUSTE || delta > MAX_AJUSTE) {
            throw new SolicitudInvalidaException("El ajuste debe estar entre -100 y 100 sellos");
        }
        String motivo = normalizarMotivo(solicitud.motivo());

        Negocio negocio = actor.getNegocio();
        Long negocioId = negocio.getId();
        Cliente cliente = clienteRepository.buscarPorIdParaActualizar(clienteId, negocioId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Cliente no encontrado"));

        FidelidadService.ConfiguracionVigente config = fidelidadService.configuracionVigente(negocioId);
        int saldoAnterior = saldoDeCliente(clienteId);
        int saldoNuevo = saldoAnterior + delta;
        if (saldoNuevo < 0) {
            throw new ConflictoConCodigoException(
                    "SALDO_INSUFICIENTE",
                    "El ajuste dejaría el saldo en negativo (saldo actual: " + saldoAnterior + ")");
        }

        Instant ahora = ahora();
        EventoSello evento = new EventoSello(
                negocio, cliente, null, TipoEventoSello.AJUSTE, delta, motivo, null, null, actor, null, ahora);
        EventoSello guardado = eventoRepository.saveAndFlush(evento);

        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("eventoId", guardado.getId());
        datos.put("clienteId", clienteId);
        datos.put("delta", delta);
        datos.put("saldoAnterior", saldoAnterior);
        datos.put("saldoNuevo", saldoNuevo);
        datos.put("motivo", motivo);
        auditoriaService.registrar(
                negocioId, actor.getId(), "sello.ajuste", "evento_sello", guardado.getId(), datos);

        return new SelloOperacionResponse(
                guardado.getId(),
                TipoEventoSello.AJUSTE.name(),
                delta,
                saldoNuevo,
                config.sellosRequeridos(),
                config.premio(),
                saldoNuevo >= config.sellosRequeridos(),
                config.activa(),
                ActorSelloDto.desde(actor),
                false);
    }

    /**
     * Canje de premio: exige saldo >= sellos_requeridos y descuenta exactamente los sellos
     * requeridos. Funciona aunque el programa esté inactivo (el cliente ya ganó su premio).
     * Bloquea la fila del cliente (FOR UPDATE) para que dos canjes simultáneos con saldo justo
     * dejen uno exitoso y el otro con 409 PREMIO_NO_DISPONIBLE.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public SelloOperacionResponse canjear(UsuarioPrincipal principal, Long clienteId, CanjearRequest solicitud) {
        Usuario actor = usuarioActual.cargarActivo(principal);
        Negocio negocio = actor.getNegocio();
        Long negocioId = negocio.getId();
        Cliente cliente = clienteRepository.buscarPorIdParaActualizar(clienteId, negocioId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Cliente no encontrado"));

        // Asegura que exista la fila de configuración (por si el negocio es nuevo) y usa la vigente.
        fidelidadService.configDeNegocio(negocioId);
        FidelidadService.ConfiguracionVigente config = fidelidadService.configuracionVigente(negocioId);
        int requeridos = config.sellosRequeridos();
        int saldoAnterior = saldoDeCliente(clienteId);
        if (saldoAnterior < requeridos) {
            throw new ConflictoConCodigoException(
                    "PREMIO_NO_DISPONIBLE",
                    "El cliente aún no tiene sellos suficientes para canjear el premio ("
                            + saldoAnterior + "/" + requeridos + ")");
        }
        String motivo = componerMotivoCanje(config.premio(), solicitud == null ? null : solicitud.motivo());
        int delta = -requeridos;
        int saldoNuevo = saldoAnterior - requeridos;

        Instant ahora = ahora();
        EventoSello evento = new EventoSello(
                negocio, cliente, null, TipoEventoSello.CANJE, delta, motivo, null, null, actor, null, ahora);
        EventoSello guardado = eventoRepository.saveAndFlush(evento);

        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("eventoId", guardado.getId());
        datos.put("clienteId", clienteId);
        datos.put("delta", delta);
        datos.put("saldoAnterior", saldoAnterior);
        datos.put("saldoNuevo", saldoNuevo);
        datos.put("premio", config.premio());
        auditoriaService.registrar(
                negocioId, actor.getId(), "sello.canje", "evento_sello", guardado.getId(), datos);

        return new SelloOperacionResponse(
                guardado.getId(),
                TipoEventoSello.CANJE.name(),
                delta,
                saldoNuevo,
                requeridos,
                config.premio(),
                saldoNuevo >= requeridos,
                config.activa(),
                ActorSelloDto.desde(actor),
                false);
    }

    // ------------------------------------------------------------------ Tarjeta: rotar y buscar

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public RotarTarjetaResponse rotar(UsuarioPrincipal principal, Long clienteId) {
        Usuario actor = usuarioActual.cargarActivo(principal);
        Long negocioId = actor.getNegocio().getId();
        Cliente cliente = clienteRepository.buscarPorIdParaActualizar(clienteId, negocioId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Cliente no encontrado"));
        TarjetaCredencialService.Credenciales credenciales = credencialService.generarPara(negocioId);
        cliente.setCredencialesTarjeta(credenciales.token(), credenciales.codigo(), ahora());
        clienteRepository.saveAndFlush(cliente);

        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("clienteId", clienteId);
        auditoriaService.registrar(
                negocioId, actor.getId(), "tarjeta.rotar", "cliente", clienteId, datos);

        return new RotarTarjetaResponse(credenciales.token(), credenciales.codigo());
    }

    @Transactional(readOnly = true)
    public TarjetaBuscadaAdminResponse buscarAdmin(UsuarioPrincipal principal, BuscarTarjetaRequest solicitud) {
        Usuario actor = usuarioActual.cargarActivo(principal);
        Long negocioId = actor.getNegocio().getId();
        Cliente cliente = buscarPorSolicitud(negocioId, solicitud);
        ResumenTarjeta resumen = resumenTarjeta(negocioId, cliente.getId());
        return new TarjetaBuscadaAdminResponse(
                cliente.getId(),
                cliente.getNombre(),
                cliente.getTelefonoE164(),
                cliente.estaBloqueado(),
                cliente.getTarjetaToken(),
                cliente.getTarjetaCodigo(),
                resumen.sellosActuales(),
                resumen.sellosRequeridos(),
                resumen.premio(),
                resumen.premioListo(),
                resumen.programaActivo());
    }

    /** Servicios activos que el barbero de la sesión tiene habilitados (contexto opcional de visita). */
    @Transactional(readOnly = true)
    public List<ServicioBarberoDto> serviciosDelBarbero(UsuarioPrincipal principal) {
        Usuario actor = usuarioActual.cargarBarberoActivo(principal);
        Long negocioId = actor.getNegocio().getId();
        Long barberoId = actor.getBarbero().getId();
        return servicioRepository.findByNegocioIdConBarberos(negocioId).stream()
                .filter(Servicio::isActivo)
                .filter(s -> s.getBarberos().stream().anyMatch(b -> b.getId().equals(barberoId)))
                .map(s -> new ServicioBarberoDto(s.getId(), s.getNombre()))
                .toList();
    }

    @Transactional(readOnly = true)
    public TarjetaBuscadaBarberoResponse buscarBarbero(UsuarioPrincipal principal, BuscarTarjetaRequest solicitud) {
        Usuario actor = usuarioActual.cargarBarberoActivo(principal);
        Long negocioId = actor.getNegocio().getId();
        Cliente cliente = buscarPorSolicitud(negocioId, solicitud);
        ResumenTarjeta resumen = resumenTarjeta(negocioId, cliente.getId());
        return new TarjetaBuscadaBarberoResponse(
                cliente.getId(),
                cliente.getNombre(),
                resumen.sellosActuales(),
                resumen.sellosRequeridos(),
                resumen.premio(),
                resumen.premioListo(),
                resumen.programaActivo());
    }

    private Cliente buscarPorSolicitud(Long negocioId, BuscarTarjetaRequest solicitud) {
        if (solicitud == null) {
            throw new SolicitudInvalidaException("Indica el código o el enlace de la tarjeta");
        }
        String token = solicitud.token() == null || solicitud.token().trim().isEmpty()
                ? null : solicitud.token().trim();
        String codigo = TarjetaCredenciales.normalizarCodigo(solicitud.codigo());
        if ((token == null) == (codigo == null)) {
            throw new SolicitudInvalidaException(
                    "Indica solo uno: el código corto o el enlace de la tarjeta");
        }
        if (token != null) {
            return clienteRepository.findByTarjetaTokenAndNegocioId(token, negocioId)
                    .orElseThrow(() -> new RecursoNoEncontradoException(MENSAJE_TARJETA_NO_ENCONTRADA));
        }
        return clienteRepository.findByNegocioIdAndTarjetaCodigo(negocioId, codigo)
                .orElseThrow(() -> new RecursoNoEncontradoException(MENSAJE_TARJETA_NO_ENCONTRADA));
    }

    // ------------------------------------------------------------------ Internos

    @Transactional(readOnly = true)
    public int saldoDeCliente(Long clienteId) {
        return (int) Math.max(0L, eventoRepository.sumarDeltaPorCliente(clienteId));
    }

    private int insertarEventoIgnorandoDuplicado(
            Long negocioId,
            Long clienteId,
            Long citaId,
            TipoEventoSello tipo,
            int delta,
            String motivo,
            Long servicioId,
            Long barberoId,
            Long usuarioId,
            String clave,
            Instant creadoEn) {
        LocalDateTime creadoUtc = LocalDateTime.ofInstant(creadoEn, ZoneOffset.UTC);
        return jdbcTemplate.update(
                SQL_INSERTAR_EVENTO,
                negocioId,
                clienteId,
                citaId,
                tipo.name(),
                delta,
                motivo,
                servicioId,
                barberoId,
                usuarioId,
                clave,
                creadoUtc);
    }

    private Long ultimoIdInsertado() {
        return jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    private Servicio cargarServicioActivo(Long negocioId, Long servicioId) {
        Servicio servicio = servicioRepository.findByIdAndNegocioId(servicioId, negocioId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Servicio no encontrado"));
        if (!servicio.isActivo()) {
            throw new SolicitudInvalidaException("El servicio no está activo");
        }
        return servicio;
    }

    private Barbero cargarBarberoActivo(Long negocioId, Long barberoId) {
        Barbero barbero = barberoRepository.findByIdAndNegocioId(barberoId, negocioId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Barbero no encontrado"));
        if (!barbero.isActivo()) {
            throw new SolicitudInvalidaException("El barbero no está activo");
        }
        return barbero;
    }

    private static String normalizarClave(String clave) {
        if (clave == null) {
            throw new SolicitudInvalidaException("La clave de idempotencia es obligatoria");
        }
        String limpia = clave.trim();
        if (limpia.isEmpty()) {
            throw new SolicitudInvalidaException("La clave de idempotencia es obligatoria");
        }
        if (limpia.length() < MIN_CLAVE || limpia.length() > MAX_CLAVE) {
            throw new SolicitudInvalidaException(
                    "La clave de idempotencia debe tener entre " + MIN_CLAVE + " y " + MAX_CLAVE + " caracteres");
        }
        if (!limpia.matches("^[A-Za-z0-9._:-]+$")) {
            throw new SolicitudInvalidaException("La clave de idempotencia contiene caracteres no permitidos");
        }
        return limpia;
    }

    private static String normalizarMotivo(String motivo) {
        if (motivo == null) {
            throw new SolicitudInvalidaException("El motivo del ajuste es obligatorio");
        }
        String limpio = motivo.trim().replaceAll("\\s+", " ");
        if (limpio.length() < MIN_MOTIVO) {
            throw new SolicitudInvalidaException(
                    "El motivo del ajuste debe tener al menos " + MIN_MOTIVO + " caracteres");
        }
        if (limpio.length() > MAX_MOTIVO) {
            throw new SolicitudInvalidaException(
                    "El motivo del ajuste no puede superar " + MAX_MOTIVO + " caracteres");
        }
        return limpio;
    }

    private static String componerMotivoCanje(String premio, String notaSolicitada) {
        String base = "Canje: " + premio;
        if (notaSolicitada != null && !notaSolicitada.trim().isEmpty()) {
            String nota = notaSolicitada.trim().replaceAll("\\s+", " ");
            base = base + " · " + nota;
        }
        if (base.length() > MAX_MOTIVO) {
            base = base.substring(0, MAX_MOTIVO).trim();
        }
        return base;
    }

    private Instant ahora() {
        return reloj.instant().truncatedTo(ChronoUnit.SECONDS);
    }
}
