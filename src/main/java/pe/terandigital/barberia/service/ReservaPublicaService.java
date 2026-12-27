package pe.terandigital.barberia.service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jakarta.persistence.EntityManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import pe.terandigital.barberia.util.TiempoNegocio;
import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.repository.BarberoRepository;
import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.repository.CitaRepository;
import pe.terandigital.barberia.model.EstadoCita;
import pe.terandigital.barberia.model.OrigenCita;
import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.repository.ClienteRepository;
import pe.terandigital.barberia.validation.TelefonoPeru;
import pe.terandigital.barberia.exception.ConflictoConCodigoException;
import pe.terandigital.barberia.exception.RecursoNoEncontradoException;
import pe.terandigital.barberia.exception.SolicitudInvalidaException;
import pe.terandigital.barberia.exception.VerificacionHumanaException;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.exception.NegocioNoEncontradoException;
import pe.terandigital.barberia.repository.NegocioRepository;
import pe.terandigital.barberia.model.Servicio;
import pe.terandigital.barberia.repository.ServicioRepository;

import pe.terandigital.barberia.config.LimitesPublicos;
import pe.terandigital.barberia.config.TurnstileProperties;
import pe.terandigital.barberia.config.WhatsAppProperties;
import pe.terandigital.barberia.dto.CancelarPublicoRequest;
import pe.terandigital.barberia.dto.CitaPublicaCreadaResponse;
import pe.terandigital.barberia.dto.CitaPublicaDetalleResponse;
import pe.terandigital.barberia.dto.CrearReservaPublicaRequest;
import pe.terandigital.barberia.dto.DisponibilidadPublicaResponse;
import pe.terandigital.barberia.dto.ReprogramarPublicoRequest;
import pe.terandigital.barberia.dto.VerificarTelefonoRequest;
import pe.terandigital.barberia.service.turnstile.VerificadorTurnstile;
import pe.terandigital.barberia.util.CalendarioIcs;
/**
 * Reserva pública (CU-01) y gestión por token (CU-02):
 * <ul>
 *   <li>Disponibilidad y alta de reserva usan las reglas públicas RN-02/RN-03/RN-05/RN-06.</li>
 *   <li>La reserva nace {@code PENDIENTE}, {@code origen = PUBLICA}, con retención
 *       {@code ahora + retencion_min} y {@code gestion_token} aleatorio de 43 caracteres.
 *       En esta fase el dueño confirma desde el panel (sin WhatsApp ni auto-confirmación).</li>
 *   <li>Anti-solape y tope por teléfono: se bloquea la fila del barbero y luego la del cliente
 *       (SELECT ... FOR UPDATE). Las escrituras usan aislamiento READ_COMMITTED para que las
 *       lecturas bloqueantes vean lo último confirmado sin gap locks entre barberos distintos.
 *       Si el cliente es nuevo se hace un upsert atómico (INSERT ... ON DUPLICATE KEY UPDATE)
 *       apoyado en la restricción única (negocio_id, telefono_e164), de modo que dos reservas
 *       simultáneas del mismo teléfono se serializan en la fila del cliente sin duplicarlo.</li>
 *   <li>Gestión por token: detalle, disponibilidad para reprogramar (excluye la propia cita),
 *       reprogramar (conserva estado; renueva retención solo si sigue PENDIENTE), cancelar e ICS.
 *       Todo dentro de la ventana de autogestión (RN-07) y auditado con usuario NULL.</li>
 * </ul>
 */
@Service
public class ReservaPublicaService {

    private static final DateTimeFormatter FORMATO_HORA = DateTimeFormatter.ofPattern("HH:mm");
    private static final List<EstadoCita> ESTADOS_ACTIVOS = CitaService.ESTADOS_ACTIVOS;
    private static final List<EstadoCita> ESTADOS_TOPE =
            List.of(EstadoCita.PENDIENTE, EstadoCita.CONFIRMADA);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int MAX_MOTIVO_CLIENTE = 150;
    private static final int MAX_MOTIVO_CANCELACION = 200;

    public static final String MENSAJE_AGENDA_INACTIVA = "La agenda pública no está activa";
    public static final String MENSAJE_TOKEN_INVALIDO = "Enlace no válido";
    public static final String MENSAJE_CLIENTE_NO_HABILITADO =
            "No podemos tomar tu reserva en línea con este número. Escríbenos por WhatsApp para ayudarte.";
    public static final String MENSAJE_VERIFICACION_NO_HABILITADA =
            "La verificación de teléfono por WhatsApp no está habilitada.";

    private static final Logger log = LoggerFactory.getLogger(ReservaPublicaService.class);

    private final NegocioRepository negocioRepository;
    private final ServicioRepository servicioRepository;
    private final BarberoRepository barberoRepository;
    private final ClienteRepository clienteRepository;
    private final CitaRepository citaRepository;
    private final DisponibilidadPublicaService disponibilidadPublicaService;
    private final JdbcTemplate jdbcTemplate;
    private final AuditoriaService auditoriaService;
    private final TarjetaCredencialService tarjetaCredencialService;
    private final LimitesPublicos limites;
    private final TurnstileProperties turnstileProperties;
    private final VerificadorTurnstile verificadorTurnstile;
    private final WhatsAppProperties whatsappProperties;
    private final CodigoWhatsAppService codigoWhatsAppService;
    private final NotificacionService notificacionService;
    private final EntityManager entityManager;
    private final TransactionTemplate transactionTemplate;
    private final Clock reloj;

    public ReservaPublicaService(
            NegocioRepository negocioRepository,
            ServicioRepository servicioRepository,
            BarberoRepository barberoRepository,
            ClienteRepository clienteRepository,
            CitaRepository citaRepository,
            DisponibilidadPublicaService disponibilidadPublicaService,
            JdbcTemplate jdbcTemplate,
            AuditoriaService auditoriaService,
            TarjetaCredencialService tarjetaCredencialService,
            LimitesPublicos limites,
            TurnstileProperties turnstileProperties,
            VerificadorTurnstile verificadorTurnstile,
            WhatsAppProperties whatsappProperties,
            CodigoWhatsAppService codigoWhatsAppService,
            NotificacionService notificacionService,
            EntityManager entityManager,
            PlatformTransactionManager transactionManager,
            Clock reloj) {
        this.negocioRepository = negocioRepository;
        this.servicioRepository = servicioRepository;
        this.barberoRepository = barberoRepository;
        this.clienteRepository = clienteRepository;
        this.citaRepository = citaRepository;
        this.disponibilidadPublicaService = disponibilidadPublicaService;
        this.jdbcTemplate = jdbcTemplate;
        this.auditoriaService = auditoriaService;
        this.tarjetaCredencialService = tarjetaCredencialService;
        this.limites = limites;
        this.turnstileProperties = turnstileProperties;
        this.verificadorTurnstile = verificadorTurnstile;
        this.whatsappProperties = whatsappProperties;
        this.codigoWhatsAppService = codigoWhatsAppService;
        this.notificacionService = notificacionService;
        this.entityManager = entityManager;
        TransactionTemplate plantilla = new TransactionTemplate(transactionManager);
        plantilla.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        this.transactionTemplate = plantilla;
        this.reloj = reloj;
    }

    // ------------------------------------------------------------------ Disponibilidad

    @Transactional(readOnly = true)
    public DisponibilidadPublicaResponse disponibilidadPublica(
            String slug, LocalDate fecha, Long servicioId, Long barberoId, String ip) {
        limites.exigirConsulta(ip);
        if (fecha == null || servicioId == null || barberoId == null) {
            throw new SolicitudInvalidaException(
                    "Los parámetros fecha, servicioId y barberoId son obligatorios");
        }
        Negocio negocio = cargarNegocio(slug);
        exigirAgendaActiva(negocio);
        Servicio servicio = cargarServicioActivo(negocio.getId(), servicioId);
        Barbero barbero = cargarBarberoActivo(negocio.getId(), barberoId);
        verificarHabilitado(servicio, barbero);

        ZoneId zona = zona(negocio);
        LocalDateTime ahoraLocal = TiempoNegocio.aLocal(ahora(), zona);
        List<LocalDateTime> slots = disponibilidadPublicaService.calcular(
                negocio, barbero.getId(), servicio.getDuracionMin(), fecha, ahoraLocal, null);
        return new DisponibilidadPublicaResponse(
                fecha, slots.stream().map(FORMATO_HORA::format).toList());
    }

    // ------------------------------------------------------------------ Crear reserva

    /**
     * Alta de reserva pública. El límite de escritura por IP, las validaciones de entrada y
     * Turnstile (HTTP externo) ocurren FUERA de la transacción; recién después se abre una
     * transacción READ_COMMITTED explícita con {@link TransactionTemplate} para el cuerpo con
     * acceso a base de datos, de modo que Cloudflare nunca retiene una conexión JDBC del pool.
     */
    public CitaPublicaCreadaResponse crearReservaPublica(
            String slug, CrearReservaPublicaRequest solicitud, String ip) {
        limites.exigirEscritura(ip);
        if (solicitud == null) {
            throw new SolicitudInvalidaException("Solicitud inválida");
        }
        String nombre = normalizarNombre(solicitud.nombre());
        String telefono = TelefonoPeru.normalizar(solicitud.telefono());
        if (!Boolean.TRUE.equals(solicitud.aceptaDatos())) {
            throw new SolicitudInvalidaException(
                    "Debes aceptar el uso de tus datos personales para reservar");
        }
        if (solicitud.servicioId() == null || solicitud.barberoId() == null || solicitud.inicio() == null) {
            throw new SolicitudInvalidaException(
                    "El servicio, el barbero y la fecha y hora de inicio son obligatorios");
        }
        if (turnstileProperties.activo()
                && !verificadorTurnstile.verificar(solicitud.turnstileToken(), ip)) {
            throw new VerificacionHumanaException();
        }
        limites.exigirTelefono(telefono);

        return transactionTemplate.execute(status -> {
        Negocio negocio = cargarNegocio(slug);
        exigirAgendaActiva(negocio);
        Long negocioId = negocio.getId();
        ZoneId zona = zona(negocio);
        Instant ahora = ahora();
        LocalDateTime ahoraLocal = TiempoNegocio.aLocal(ahora, zona);

        Servicio servicio = cargarServicioActivo(negocioId, solicitud.servicioId());
        Barbero barbero = cargarBarberoActivo(negocioId, solicitud.barberoId());
        verificarHabilitado(servicio, barbero);

        LocalDateTime inicioLocal = solicitud.inicio();
        int duracionMin = servicio.getDuracionMin();
        LocalDateTime finLocal = inicioLocal.plusMinutes(duracionMin);
        validarInicioPublico(negocio, barbero.getId(), duracionMin, inicioLocal, ahoraLocal, null);

        // Anti-solape: se bloquea la fila del barbero y se revalida el solape con lectura bloqueante.
        barberoRepository.bloquearPorId(barbero.getId())
                .orElseThrow(() -> new RecursoNoEncontradoException("Barbero no encontrado"));
        Instant inicioUtc = TiempoNegocio.aUtc(inicioLocal, zona);
        Instant finUtc = TiempoNegocio.aUtc(finLocal, zona);
        List<Cita> solapadas = citaRepository.buscarSolapadasActivasParaActualizar(
                barbero.getId(), ESTADOS_ACTIVOS, inicioUtc, finUtc, -1L);
        if (!solapadas.isEmpty()) {
            throw horarioOcupado();
        }

        // Cliente por teléfono (bloqueado FOR UPDATE). Si es nuevo se crea con su tarjeta.
        ClienteReserva clienteReserva = obtenerOCrearClienteBloqueado(negocioId, telefono, nombre, ahora);
        Cliente cliente = clienteReserva.cliente();
        if (cliente.estaBloqueado()) {
            throw new ConflictoConCodigoException("CLIENTE_NO_HABILITADO", MENSAJE_CLIENTE_NO_HABILITADO);
        }
        long activas = citaRepository.contarActivasFuturas(cliente.getId(), ESTADOS_TOPE, ahora);
        if (activas >= negocio.getMaxCitasActivasTelefono()) {
            throw new ConflictoConCodigoException(
                    "LIMITE_CITAS_ACTIVAS", mensajeLimiteCitas(negocio.getMaxCitasActivasTelefono()));
        }
        cliente.registrarConsentimientoSiFalta(ahora);

        Cita cita = new Cita(
                negocio,
                cliente,
                barbero,
                servicio,
                inicioUtc,
                finUtc,
                EstadoCita.PENDIENTE,
                OrigenCita.PUBLICA,
                servicio.getNombre(),
                servicio.getPrecio(),
                duracionMin,
                ahora);
        cita.setGestionToken(generarToken());
        cita.setRetencionHasta(ahora.plusSeconds(negocio.getRetencionMin() * 60L));
        Cita guardada = citaRepository.saveAndFlush(cita);

        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("citaId", guardada.getId());
        datos.put("clienteId", cliente.getId());
        datos.put("barberoId", barbero.getId());
        datos.put("servicioId", servicio.getId());
        datos.put("inicio", inicioLocal.toString());
        datos.put("fin", finLocal.toString());
        datos.put("estado", guardada.getEstado().name());
        datos.put("origen", guardada.getOrigen().name());
        datos.put("retencionHasta", TiempoNegocio.aLocal(guardada.getRetencionHasta(), zona).toString());
        auditoriaService.registrar(
                negocioId, null, "cita.crear_publica", "cita", guardada.getId(), datos);

        boolean requiereVerificacion = whatsappProperties.verificacionActiva()
                && cliente.getTelefonoVerificadoEn() == null
                && !cliente.estaOptOutMensajes();
        if (requiereVerificacion) {
            CodigoWhatsAppService.CodigoEmitido emitido = codigoWhatsAppService.emitirCodigo(
                    negocio, cliente, ahora, false);
            programarEnvioCodigo(emitido, guardada.getId());
        }

        return CitaPublicaCreadaResponse.desde(
                guardada,
                zona,
                clienteReserva.creado() ? clienteReserva.tarjetaToken() : null,
                requiereVerificacion);
        });
    }

    // ------------------------------------------------------------------ Gestión por token

    @Transactional(readOnly = true)
    public CitaPublicaDetalleResponse obtenerCitaPublica(String token, String ip) {
        limites.exigirConsulta(ip);
        Cita cita = cargarPorToken(token);
        ZoneId zona = zona(cita.getNegocio());
        return detallePublico(cita, zona, ahora());
    }

    @Transactional(readOnly = true)
    public DisponibilidadPublicaResponse disponibilidadGestion(String token, LocalDate fecha, String ip) {
        limites.exigirConsulta(ip);
        if (fecha == null) {
            throw new SolicitudInvalidaException("El parámetro fecha es obligatorio");
        }
        Cita cita = cargarPorToken(token);
        Negocio negocio = cita.getNegocio();
        exigirAgendaActiva(negocio);
        exigirEstadoReprogramable(cita.getEstado());
        Instant ahora = ahora();
        exigirDentroDeVentana(cita, negocio, ahora, "reprogramar");
        ZoneId zona = zona(negocio);
        List<LocalDateTime> slots = disponibilidadPublicaService.calcular(
                negocio,
                cita.getBarbero().getId(),
                cita.getDuracionMin(),
                fecha,
                TiempoNegocio.aLocal(ahora, zona),
                cita.getId());
        return new DisponibilidadPublicaResponse(
                fecha, slots.stream().map(FORMATO_HORA::format).toList());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CitaPublicaDetalleResponse reprogramarPublica(
            String token, ReprogramarPublicoRequest solicitud, String ip) {
        limites.exigirEscritura(ip);
        if (solicitud == null || solicitud.inicio() == null) {
            throw new SolicitudInvalidaException("La fecha y hora de inicio son obligatorias");
        }
        Cita cita = cargarPorToken(token);
        Negocio negocio = cita.getNegocio();
        ZoneId zona = zona(negocio);
        Instant ahora = ahora();
        LocalDateTime ahoraLocal = TiempoNegocio.aLocal(ahora, zona);

        exigirAgendaActiva(negocio);
        exigirEstadoReprogramable(cita.getEstado());
        exigirDentroDeVentana(cita, negocio, ahora, "reprogramar");

        LocalDateTime inicioLocal = solicitud.inicio();
        int duracionMin = cita.getDuracionMin();
        LocalDateTime finLocal = inicioLocal.plusMinutes(duracionMin);
        Long barberoId = cita.getBarbero().getId();
        validarInicioPublico(negocio, barberoId, duracionMin, inicioLocal, ahoraLocal, cita.getId());

        // Mismo orden de bloqueo que el panel: primero el barbero, luego la cita.
        barberoRepository.bloquearPorId(barberoId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Barbero no encontrado"));
        Cita bloqueada = citaRepository.bloquearPorId(cita.getId())
                .orElseThrow(() -> new RecursoNoEncontradoException(MENSAJE_TOKEN_INVALIDO));
        entityManager.refresh(bloqueada);
        exigirEstadoReprogramable(bloqueada.getEstado());
        exigirDentroDeVentana(bloqueada, negocio, ahora, "reprogramar");

        Instant inicioUtc = TiempoNegocio.aUtc(inicioLocal, zona);
        Instant finUtc = TiempoNegocio.aUtc(finLocal, zona);
        List<Cita> solapadas = citaRepository.buscarSolapadasActivasParaActualizar(
                barberoId, ESTADOS_ACTIVOS, inicioUtc, finUtc, bloqueada.getId());
        if (!solapadas.isEmpty()) {
            throw horarioOcupado();
        }

        LocalDateTime inicioAnterior = TiempoNegocio.aLocal(bloqueada.getInicio(), zona);
        bloqueada.setInicio(inicioUtc);
        bloqueada.setFin(finUtc);
        bloqueada.setActualizadoEn(ahora);
        boolean renuevaRetencion = bloqueada.getEstado() == EstadoCita.PENDIENTE;
        if (renuevaRetencion) {
            bloqueada.setRetencionHasta(ahora.plusSeconds(negocio.getRetencionMin() * 60L));
        }
        Cita guardada = citaRepository.saveAndFlush(bloqueada);

        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("citaId", guardada.getId());
        datos.put("inicioAnterior", inicioAnterior.toString());
        datos.put("inicio", inicioLocal.toString());
        datos.put("fin", finLocal.toString());
        datos.put("estado", guardada.getEstado().name());
        datos.put("retencionRenovada", renuevaRetencion);
        auditoriaService.registrar(
                negocio.getId(), null, "cita.reprogramar_publica", "cita", guardada.getId(), datos);
        notificacionService.reprogramarRecordatorios(guardada, ahora);

        return detallePublico(guardada, zona, ahora);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CitaPublicaDetalleResponse cancelarPublica(
            String token, CancelarPublicoRequest solicitud, String ip) {
        limites.exigirEscritura(ip);
        String motivoCliente = solicitud == null ? null : solicitud.motivo();
        if (motivoCliente != null && motivoCliente.length() > MAX_MOTIVO_CLIENTE) {
            throw new SolicitudInvalidaException(
                    "El motivo de cancelación no puede superar " + MAX_MOTIVO_CLIENTE + " caracteres");
        }
        Cita cita = cargarPorToken(token);
        Negocio negocio = cita.getNegocio();
        ZoneId zona = zona(negocio);
        Instant ahora = ahora();

        exigirEstadoCancelable(cita.getEstado());
        exigirDentroDeVentana(cita, negocio, ahora, "cancelar");

        Cita bloqueada = citaRepository.bloquearPorId(cita.getId())
                .orElseThrow(() -> new RecursoNoEncontradoException(MENSAJE_TOKEN_INVALIDO));
        entityManager.refresh(bloqueada);
        exigirEstadoCancelable(bloqueada.getEstado());
        exigirDentroDeVentana(bloqueada, negocio, ahora, "cancelar");

        String motivo = "Cancelada por el cliente";
        if (motivoCliente != null && !motivoCliente.trim().isEmpty()) {
            String compuesto = motivo + ": " + motivoCliente.trim();
            motivo = compuesto.length() > MAX_MOTIVO_CANCELACION
                    ? compuesto.substring(0, MAX_MOTIVO_CANCELACION)
                    : compuesto;
        }
        EstadoCita estadoAnterior = bloqueada.getEstado();
        bloqueada.setEstado(EstadoCita.CANCELADA);
        bloqueada.setCanceladaEn(ahora);
        bloqueada.setMotivoCancelacion(motivo);
        bloqueada.setActualizadoEn(ahora);
        Cita guardada = citaRepository.saveAndFlush(bloqueada);

        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("citaId", guardada.getId());
        datos.put("estadoAnterior", estadoAnterior.name());
        datos.put("estado", guardada.getEstado().name());
        datos.put("motivo", motivo);
        auditoriaService.registrar(
                negocio.getId(), null, "cita.cancelar_publica", "cita", guardada.getId(), datos);
        notificacionService.cancelarPendientesDeCita(guardada.getId(), ahora);

        return detallePublico(guardada, zona, ahora);
    }

    @Transactional(readOnly = true)
    public CalendarioIcs.Resultado calendarioIcs(String token, String ip, String baseUrl) {
        limites.exigirConsulta(ip);
        Cita cita = cargarPorToken(token);
        String enlace = null;
        if (baseUrl != null && !baseUrl.isBlank()) {
            String base = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
            enlace = base + "/b/" + cita.getNegocio().getSlug() + "/cita/" + cita.getGestionToken();
        }
        return CalendarioIcs.generar(cita, zona(cita.getNegocio()), ahora(), enlace);
    }

    // ------------------------------------------------------------------ Verificación de teléfono

    /**
     * Verifica el teléfono de la cita con el código OTP activo. Responde el detalle público con
     * el estado de la cita; cualquier código inválido, vencido, consumido o agotado devuelve el
     * mismo 400 genérico. Los intentos fallidos se conservan aunque la petición termine en 400.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, noRollbackFor = SolicitudInvalidaException.class)
    public CitaPublicaDetalleResponse verificarTelefonoPublico(
            String token, VerificarTelefonoRequest solicitud, String ip) {
        limites.exigirVerificacionIp(ip);
        Cita cita = cargarPorToken(token);
        if (!whatsappProperties.verificacionActiva()) {
            throw new ConflictoConCodigoException(
                    "VERIFICACION_NO_HABILITADA", MENSAJE_VERIFICACION_NO_HABILITADA);
        }
        String codigo = normalizarCodigo(solicitud == null ? null : solicitud.codigo());
        if (codigo == null) {
            throw new SolicitudInvalidaException(CodigoWhatsAppService.MENSAJE_CODIGO_INVALIDO);
        }
        Long negocioId = cita.getNegocio().getId();
        Cliente cliente = clienteRepository.buscarPorIdParaActualizar(cita.getCliente().getId(), negocioId)
                .orElseThrow(() -> new RecursoNoEncontradoException(MENSAJE_TOKEN_INVALIDO));
        entityManager.refresh(cliente);
        limites.exigirVerificacionTelefono(cliente.getTelefonoE164());

        Instant ahora = ahora();
        CodigoWhatsAppService.ResultadoVerificacion resultado = codigoWhatsAppService.verificarCodigo(
                negocioId, cliente, codigo, cita.getId(), ahora);
        if (resultado != CodigoWhatsAppService.ResultadoVerificacion.OK) {
            throw new SolicitudInvalidaException(CodigoWhatsAppService.MENSAJE_CODIGO_INVALIDO);
        }
        return detallePublico(cita, zona(cita.getNegocio()), ahora);
    }

    /**
     * Reenvía un código OTP para una cita PENDIENTE con teléfono sin verificar. Respeta el
     * cooldown de 60 s, el tope de emisiones por teléfono y los límites por IP/teléfono.
     * Si el teléfono ya está verificado responde 200 idempotente sin crear ni enviar códigos.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CitaPublicaDetalleResponse reenviarCodigoPublico(String token, String ip) {
        limites.exigirReenvioIp(ip);
        Cita cita = cargarPorToken(token);
        if (!whatsappProperties.verificacionActiva()) {
            throw new ConflictoConCodigoException(
                    "VERIFICACION_NO_HABILITADA", MENSAJE_VERIFICACION_NO_HABILITADA);
        }
        if (cita.getEstado() != EstadoCita.PENDIENTE) {
            throw new ConflictoConCodigoException(
                    "ESTADO_NO_PERMITIDO",
                    "No se puede reenviar el código para una cita en estado " + cita.getEstado());
        }
        Long negocioId = cita.getNegocio().getId();
        Cliente cliente = clienteRepository.buscarPorIdParaActualizar(cita.getCliente().getId(), negocioId)
                .orElseThrow(() -> new RecursoNoEncontradoException(MENSAJE_TOKEN_INVALIDO));
        entityManager.refresh(cliente);
        if (cliente.estaOptOutMensajes()) {
            throw new ConflictoConCodigoException(
                    CodigoWhatsAppService.CODIGO_OPT_OUT, CodigoWhatsAppService.MENSAJE_OPT_OUT);
        }
        Instant ahora = ahora();
        ZoneId zona = zona(cita.getNegocio());
        if (cliente.getTelefonoVerificadoEn() != null) {
            return detallePublico(cita, zona, ahora);
        }
        CodigoWhatsAppService.CodigoEmitido emitido = codigoWhatsAppService.emitirCodigo(
                cita.getNegocio(), cliente, ahora, true);
        programarEnvioCodigo(emitido, cita.getId());
        return detallePublico(cita, zona, ahora);
    }

    // ------------------------------------------------------------------ Internos

    private static String normalizarCodigo(String entrada) {
        if (entrada == null) {
            return null;
        }
        String codigo = entrada.trim();
        return codigo.matches("\\d{6}") ? codigo : null;
    }

    private void programarEnvioCodigo(CodigoWhatsAppService.CodigoEmitido emitido, Long citaId) {
        Runnable envio = () -> {
            try {
                codigoWhatsAppService.enviarCodigo(emitido.id(), emitido.codigoPlano(), citaId);
            } catch (RuntimeException ex) {
                log.warn("No se pudo procesar el envío del código de verificación (codigoId={}): {}",
                        emitido.id(), ex.getClass().getSimpleName());
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    envio.run();
                }
            });
        } else {
            envio.run();
        }
    }

    /** Resultado del upsert de cliente: si se creó en esta solicitud, su token de tarjeta nuevo. */
    private record ClienteReserva(Cliente cliente, boolean creado, String tarjetaToken) {
    }

    private ClienteReserva obtenerOCrearClienteBloqueado(
            Long negocioId, String telefono, String nombre, Instant ahora) {
        // Credenciales nuevas para la tarjeta: si el cliente ya existe, el ON DUPLICATE KEY no
        // las escribe (solo actualiza id) y se detecta que no fue creado en esta solicitud.
        TarjetaCredencialService.Credenciales credenciales = tarjetaCredencialService.generarPara(negocioId);
        // Upsert atómico: inserta al cliente si falta o bloquea la fila existente sin pisar sus
        // datos (nombre, consentimiento previo, bloqueo, no-shows, tarjeta). La restricción única
        // (negocio_id, telefono_e164) garantiza un solo cliente por teléfono aunque haya carrera.
        LocalDateTime ahoraUtc = LocalDateTime.ofInstant(ahora, ZoneOffset.UTC);
        jdbcTemplate.update(
                """
                INSERT INTO cliente (negocio_id, telefono_e164, nombre, bloqueado_en, acepta_datos_en,
                                     no_show_total, tarjeta_token, tarjeta_codigo, creado_en, actualizado_en)
                VALUES (?, ?, ?, NULL, ?, 0, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE id = LAST_INSERT_ID(id)
                """,
                negocioId,
                telefono,
                nombre,
                ahoraUtc,
                credenciales.token(),
                credenciales.codigo(),
                ahoraUtc,
                ahoraUtc);
        Cliente cliente = clienteRepository.buscarPorTelefonoParaActualizar(negocioId, telefono)
                .orElseThrow(() -> new ConflictoConCodigoException(
                        "RESERVA_EN_CURSO",
                        "No se pudo completar la reserva por un intento simultáneo. Inténtalo de nuevo."));
        boolean creado = credenciales.token().equals(cliente.getTarjetaToken());
        return new ClienteReserva(cliente, creado, credenciales.token());
    }

    private void validarInicioPublico(
            Negocio negocio,
            Long barberoId,
            int duracionMin,
            LocalDateTime inicioLocal,
            LocalDateTime ahoraLocal,
            Long excluirCitaId) {
        LocalDate fecha = inicioLocal.toLocalDate();
        List<LocalDateTime> slots = disponibilidadPublicaService.calcular(
                negocio, barberoId, duracionMin, fecha, ahoraLocal, excluirCitaId);
        if (slots.contains(inicioLocal)) {
            return;
        }
        LocalDate hoy = ahoraLocal.toLocalDate();
        if (inicioLocal.isBefore(ahoraLocal.plusMinutes(negocio.getAntelacionMinimaMin()))) {
            throw new ConflictoConCodigoException(
                    "HORARIO_NO_DISPONIBLE",
                    "Debes reservar con al menos " + negocio.getAntelacionMinimaMin()
                            + " minutos de anticipación.");
        }
        if (fecha.isAfter(hoy.plusDays(negocio.getHorizonteDias()))) {
            throw new ConflictoConCodigoException(
                    "HORARIO_NO_DISPONIBLE",
                    "Solo puedes reservar hasta " + negocio.getHorizonteDias() + " días adelante.");
        }
        throw new ConflictoConCodigoException(
                "HORARIO_NO_DISPONIBLE",
                "El horario seleccionado no está disponible. Elige otra hora.");
    }

    private CitaPublicaDetalleResponse detallePublico(Cita cita, ZoneId zona, Instant ahora) {
        boolean dentroDeVentana = dentroDeVentana(cita, cita.getNegocio(), ahora);
        return CitaPublicaDetalleResponse.desde(
                cita, zona, dentroDeVentana, whatsappProperties.verificacionActiva());
    }

    private void exigirEstadoReprogramable(EstadoCita estado) {
        if (estado != EstadoCita.PENDIENTE && estado != EstadoCita.CONFIRMADA) {
            throw new ConflictoConCodigoException(
                    "ESTADO_NO_PERMITIDO",
                    "No se puede reprogramar una cita en estado " + estado);
        }
    }

    private void exigirEstadoCancelable(EstadoCita estado) {
        if (estado != EstadoCita.PENDIENTE && estado != EstadoCita.CONFIRMADA) {
            throw new ConflictoConCodigoException(
                    "ESTADO_NO_PERMITIDO",
                    "No se puede cancelar una cita en estado " + estado);
        }
    }

    private void exigirDentroDeVentana(Cita cita, Negocio negocio, Instant ahora, String accion) {
        if (!dentroDeVentana(cita, negocio, ahora)) {
            throw new ConflictoConCodigoException(
                    "FUERA_DE_VENTANA",
                    "Ya no puedes " + accion + " esta cita en línea. Contacta al negocio.");
        }
    }

    private static boolean dentroDeVentana(Cita cita, Negocio negocio, Instant ahora) {
        Instant limite = cita.getInicio().minusSeconds(negocio.getVentanaCancelacionMin() * 60L);
        return !ahora.isAfter(limite);
    }

    private static ConflictoConCodigoException horarioOcupado() {
        return new ConflictoConCodigoException(
                "HORARIO_NO_DISPONIBLE",
                "Ese horario ya no está disponible. Elige otra hora.");
    }

    private static String mensajeLimiteCitas(int maximo) {
        if (maximo <= 1) {
            return "Ya tienes una cita activa. Gestiona tu cita desde tu enlace o escríbenos por WhatsApp.";
        }
        return "Ya tienes " + maximo + " citas activas, el máximo permitido. Gestiona una de tus citas o escríbenos por WhatsApp.";
    }

    private Negocio cargarNegocio(String slug) {
        if (slug == null || slug.isBlank()) {
            throw new NegocioNoEncontradoException();
        }
        return negocioRepository.findBySlug(slug)
                .orElseThrow(NegocioNoEncontradoException::new);
    }

    private static void exigirAgendaActiva(Negocio negocio) {
        if (!negocio.isAgendaPublicaActiva()) {
            throw new ConflictoConCodigoException("AGENDA_INACTIVA", MENSAJE_AGENDA_INACTIVA);
        }
    }

    private Cita cargarPorToken(String token) {
        if (token == null || token.isBlank()) {
            throw new RecursoNoEncontradoException(MENSAJE_TOKEN_INVALIDO);
        }
        return citaRepository.findByGestionTokenConDetalle(token)
                .orElseThrow(() -> new RecursoNoEncontradoException(MENSAJE_TOKEN_INVALIDO));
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

    private void verificarHabilitado(Servicio servicio, Barbero barbero) {
        boolean habilitado = servicio.getBarberos().stream()
                .anyMatch(b -> b.getId().equals(barbero.getId()));
        if (!habilitado) {
            throw new SolicitudInvalidaException("El barbero no realiza este servicio");
        }
    }

    private static String normalizarNombre(String entrada) {
        if (entrada == null) {
            throw new SolicitudInvalidaException("El nombre es obligatorio");
        }
        String nombre = entrada.trim().replaceAll("\\s+", " ");
        if (nombre.isEmpty()) {
            throw new SolicitudInvalidaException("El nombre es obligatorio");
        }
        if (nombre.length() > 120) {
            throw new SolicitudInvalidaException("El nombre no puede superar 120 caracteres");
        }
        return nombre;
    }

    /** 32 bytes aleatorios en base64url sin padding: 43 caracteres [A-Za-z0-9_-]. */
    static String generarToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static ZoneId zona(Negocio negocio) {
        return TiempoNegocio.zona(negocio.getZonaHoraria());
    }

    private Instant ahora() {
        return reloj.instant().truncatedTo(ChronoUnit.SECONDS);
    }
}
