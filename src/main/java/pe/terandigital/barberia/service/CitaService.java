package pe.terandigital.barberia.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.terandigital.barberia.model.Bloqueo;
import pe.terandigital.barberia.repository.BloqueoRepository;
import pe.terandigital.barberia.config.WhatsAppProperties;
import pe.terandigital.barberia.model.HorarioBarbero;
import pe.terandigital.barberia.repository.HorarioBarberoRepository;
import pe.terandigital.barberia.model.HorarioNegocio;
import pe.terandigital.barberia.repository.HorarioNegocioRepository;
import pe.terandigital.barberia.util.TiempoNegocio;
import pe.terandigital.barberia.security.UsuarioPrincipal;
import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.repository.BarberoRepository;
import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.repository.ClienteRepository;
import pe.terandigital.barberia.exception.ConflictoConCodigoException;
import pe.terandigital.barberia.exception.ConflictoException;
import pe.terandigital.barberia.exception.RecursoNoEncontradoException;
import pe.terandigital.barberia.exception.SolicitudInvalidaException;
import pe.terandigital.barberia.util.CalculadoraDisponibilidad;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.model.Servicio;
import pe.terandigital.barberia.repository.ServicioRepository;
import pe.terandigital.barberia.model.Usuario;

import pe.terandigital.barberia.dto.AgendaAdminResponse;
import pe.terandigital.barberia.dto.AgendaBarberoResponse;
import pe.terandigital.barberia.dto.CancelarCitaRequest;
import pe.terandigital.barberia.dto.CitaDto;
import pe.terandigital.barberia.dto.CrearCitaRequest;
import pe.terandigital.barberia.dto.CruceCitaDto;
import pe.terandigital.barberia.dto.DisponibilidadResponse;
import pe.terandigital.barberia.dto.ReprogramarCitaRequest;
import pe.terandigital.barberia.exception.CruceCitaException;
import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.model.EstadoCita;
import pe.terandigital.barberia.model.OrigenCita;
import pe.terandigital.barberia.repository.CitaRepository;
/**
 * Agenda, citas manuales y acciones de estado (Tajada 4).
 *
 * <p>Reglas clave:
 * <ul>
 *   <li>La API trabaja en fecha-hora local del negocio (sin offset) y la base guarda UTC.</li>
 *   <li>La cita manual nace CONFIRMADA con origen ADMIN y snapshots del servicio; no exige
 *       grilla ni antelación mínima, pero debe caer completa dentro de la intersección horario
 *       negocio ∩ barbero y no superponerse con bloqueos.</li>
 *   <li>Anti-solape: la comprobación y la escritura ocurren en una transacción que bloquea la
 *       fila del barbero con SELECT ... FOR UPDATE (RN-04). Solo se permite cruzar citas
 *       CONFIRMADA con aviso "aún no llega" y con {@code forzarCruce=true} (RN-14/RN-15).</li>
 *   <li>Cualquier transición inválida responde 409; todas las acciones se auditan en la misma
 *       transacción.</li>
 * </ul>
 */
@Service
public class CitaService {

    public static final List<EstadoCita> ESTADOS_ACTIVOS =
            List.of(EstadoCita.PENDIENTE, EstadoCita.CONFIRMADA, EstadoCita.EN_ATENCION);

    /** Horizonte amplio para la disponibilidad del dueño: sin límite práctico de días. */
    private static final int HORIZONTE_ADMIN_DIAS = 36500;

    private static final DateTimeFormatter FORMATO_HORA = DateTimeFormatter.ofPattern("HH:mm");

    private enum AccionCita {
        CONFIRMAR("cita.confirmar", "confirmar"),
        AVISO_NO_LLEGA("cita.aviso_no_llega", "marcar el aviso 'aún no llega' en"),
        ATENDER("cita.atender", "atender"),
        FINALIZAR("cita.finalizar", "finalizar"),
        NO_ASISTIO("cita.no_asistio", "marcar como no asistió"),
        CANCELAR("cita.cancelar", "cancelar"),
        VOLVER_A_ESPERA("cita.volver_a_espera", "devolver a espera");

        private final String auditoria;
        private final String verbo;

        AccionCita(String auditoria, String verbo) {
            this.auditoria = auditoria;
            this.verbo = verbo;
        }
    }

    private record TramoDia(int diaSemana, LocalTime horaInicio, LocalTime horaFin) {
    }

    private record IntervaloLocal(LocalDateTime inicio, LocalDateTime fin) {
    }

    private record RangoDia(String horaInicio, String horaFin) {
    }

    private final CitaRepository citaRepository;
    private final ClienteRepository clienteRepository;
    private final BarberoRepository barberoRepository;
    private final ServicioRepository servicioRepository;
    private final HorarioNegocioRepository horarioNegocioRepository;
    private final HorarioBarberoRepository horarioBarberoRepository;
    private final BloqueoRepository bloqueoRepository;
    private final AuditoriaService auditoriaService;
    private final UsuarioActualService usuarioActual;
    private final SelloService selloService;
    private final WhatsAppProperties whatsappProperties;
    private final NotificacionService notificacionService;
    private final Clock reloj;

    public CitaService(
            CitaRepository citaRepository,
            ClienteRepository clienteRepository,
            BarberoRepository barberoRepository,
            ServicioRepository servicioRepository,
            HorarioNegocioRepository horarioNegocioRepository,
            HorarioBarberoRepository horarioBarberoRepository,
            BloqueoRepository bloqueoRepository,
            AuditoriaService auditoriaService,
            UsuarioActualService usuarioActual,
            SelloService selloService,
            WhatsAppProperties whatsappProperties,
            NotificacionService notificacionService,
            Clock reloj) {
        this.citaRepository = citaRepository;
        this.clienteRepository = clienteRepository;
        this.barberoRepository = barberoRepository;
        this.servicioRepository = servicioRepository;
        this.horarioNegocioRepository = horarioNegocioRepository;
        this.horarioBarberoRepository = horarioBarberoRepository;
        this.bloqueoRepository = bloqueoRepository;
        this.auditoriaService = auditoriaService;
        this.usuarioActual = usuarioActual;
        this.selloService = selloService;
        this.whatsappProperties = whatsappProperties;
        this.notificacionService = notificacionService;
        this.reloj = reloj;
    }

    // ------------------------------------------------------------------ Consultas

    @Transactional(readOnly = true)
    public AgendaAdminResponse agendaAdmin(UsuarioPrincipal principal, LocalDate fecha, Long barberoId) {
        Usuario usuario = usuarioActual.cargarActivo(principal);
        Negocio negocio = usuario.getNegocio();
        Long negocioId = negocio.getId();
        ZoneId zona = zona(negocio);
        LocalDate dia = fecha == null ? ahoraLocal(zona).toLocalDate() : fecha;

        if (barberoId != null) {
            barberoRepository.findByIdAndNegocioId(barberoId, negocioId)
                    .orElseThrow(() -> new RecursoNoEncontradoException("Barbero no encontrado"));
        }

        Instant desde = inicioDelDiaUtc(dia, zona);
        Instant hasta = inicioDelDiaUtc(dia.plusDays(1), zona);
        List<Cita> citas = barberoId == null
                ? citaRepository.delDia(negocioId, desde, hasta)
                : citaRepository.delDiaDeBarbero(negocioId, barberoId, desde, hasta);

        List<AgendaAdminResponse.BarberoAgendaDto> barberos = barberoRepository
                .findByNegocioIdOrderByOrdenAscNombreAscIdAsc(negocioId).stream()
                .map(b -> new AgendaAdminResponse.BarberoAgendaDto(b.getId(), b.getNombre()))
                .toList();
        RangoDia rango = rangoNegocio(negocioId, dia);
        return new AgendaAdminResponse(
                dia,
                rango.horaInicio(),
                rango.horaFin(),
                barberos,
                citas.stream().map(c -> CitaDto.desde(c, zona, true)).toList());
    }

    @Transactional(readOnly = true)
    public AgendaBarberoResponse agendaBarbero(UsuarioPrincipal principal, LocalDate fecha) {
        Usuario usuario = usuarioActual.cargarBarberoActivo(principal);
        Negocio negocio = usuario.getNegocio();
        Long negocioId = negocio.getId();
        Long barberoId = usuario.getBarbero().getId();
        ZoneId zona = zona(negocio);
        LocalDate dia = fecha == null ? ahoraLocal(zona).toLocalDate() : fecha;

        Instant desde = inicioDelDiaUtc(dia, zona);
        Instant hasta = inicioDelDiaUtc(dia.plusDays(1), zona);
        List<Cita> citas = citaRepository.delDiaDeBarbero(negocioId, barberoId, desde, hasta);
        RangoDia rango = rangoNegocio(negocioId, dia);
        return new AgendaBarberoResponse(
                dia,
                rango.horaInicio(),
                rango.horaFin(),
                citas.stream().map(c -> CitaDto.desde(c, zona, false)).toList());
    }

    @Transactional(readOnly = true)
    public DisponibilidadResponse disponibilidadAdmin(
            UsuarioPrincipal principal, LocalDate fecha, Long servicioId, Long barberoId) {
        if (fecha == null || servicioId == null || barberoId == null) {
            throw new SolicitudInvalidaException(
                    "Los parámetros fecha, servicioId y barberoId son obligatorios");
        }
        Usuario usuario = usuarioActual.cargarActivo(principal);
        Negocio negocio = usuario.getNegocio();
        Long negocioId = negocio.getId();
        ZoneId zona = zona(negocio);
        Servicio servicio = cargarServicioActivo(negocioId, servicioId);
        Barbero barbero = cargarBarberoActivo(negocioId, barberoId);
        verificarHabilitado(servicio, barbero);

        LocalDateTime ahoraLocal = ahoraLocal(zona);
        List<LocalDateTime> slots = calcularDisponibilidad(
                negocio, servicio, barbero, fecha, ahoraLocal, zona);
        List<String> horas = slots.stream().map(FORMATO_HORA::format).toList();
        return new DisponibilidadResponse(fecha, horas);
    }

    // ------------------------------------------------------------------ Cita manual

    @Transactional
    public CitaDto crear(UsuarioPrincipal principal, CrearCitaRequest solicitud) {
        Usuario usuario = usuarioActual.cargarActivo(principal);
        Negocio negocio = usuario.getNegocio();
        Long negocioId = negocio.getId();
        ZoneId zona = zona(negocio);
        Instant ahora = ahora();
        LocalDateTime ahoraLocal = TiempoNegocio.aLocal(ahora, zona);

        Servicio servicio = cargarServicioActivo(negocioId, solicitud.servicioId());
        Barbero barbero = cargarBarberoActivo(negocioId, solicitud.barberoId());
        verificarHabilitado(servicio, barbero);
        Cliente cliente = clienteRepository.findByIdAndNegocioId(solicitud.clienteId(), negocioId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Cliente no encontrado"));
        if (cliente.estaBloqueado()) {
            throw new SolicitudInvalidaException(
                    "El cliente está bloqueado; desbloquéalo antes de crearle una cita");
        }

        LocalDateTime inicioLocal = solicitud.inicio();
        int duracionMin = servicio.getDuracionMin();
        LocalDateTime finLocal = inicioLocal.plusMinutes(duracionMin);
        validarHorarioYBloqueos(negocioId, barbero.getId(), inicioLocal, finLocal, ahoraLocal, zona);

        // Bloqueo de la fila del barbero: serializa la comprobación de solape y la inserción.
        barberoRepository.bloquearPorId(barbero.getId())
                .orElseThrow(() -> new RecursoNoEncontradoException("Barbero no encontrado"));
        Instant inicioUtc = TiempoNegocio.aUtc(inicioLocal, zona);
        Instant finUtc = TiempoNegocio.aUtc(finLocal, zona);
        List<Cita> solapadas = citaRepository.buscarSolapadasActivasParaActualizar(
                barbero.getId(), ESTADOS_ACTIVOS, inicioUtc, finUtc, -1L);
        resolverCruce(solapadas, solicitud.fuerzaCruce(), zona);

        Cita cita = new Cita(
                negocio,
                cliente,
                barbero,
                servicio,
                inicioUtc,
                finUtc,
                EstadoCita.CONFIRMADA,
                OrigenCita.ADMIN,
                servicio.getNombre(),
                servicio.getPrecio(),
                duracionMin,
                ahora);
        Cita guardada = citaRepository.saveAndFlush(cita);

        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("citaId", guardada.getId());
        datos.put("clienteId", cliente.getId());
        datos.put("barberoId", barbero.getId());
        datos.put("servicioId", servicio.getId());
        datos.put("inicio", inicioLocal.toString());
        datos.put("fin", finLocal.toString());
        datos.put("estado", guardada.getEstado().name());
        datos.put("forzarCruce", solicitud.fuerzaCruce());
        auditoriaService.registrar(
                negocioId, usuario.getId(), "cita.crear", "cita", guardada.getId(), datos);

        return CitaDto.desde(guardada, zona, true);
    }

    @Transactional
    public CitaDto reprogramar(UsuarioPrincipal principal, Long citaId, ReprogramarCitaRequest solicitud) {
        Usuario usuario = usuarioActual.cargarActivo(principal);
        Negocio negocio = usuario.getNegocio();
        Long negocioId = negocio.getId();
        ZoneId zona = zona(negocio);
        Instant ahora = ahora();
        LocalDateTime ahoraLocal = TiempoNegocio.aLocal(ahora, zona);

        Cita cita = citaRepository.findByIdConDetalle(citaId, negocioId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Cita no encontrada"));
        if (cita.getEstado() != EstadoCita.PENDIENTE && cita.getEstado() != EstadoCita.CONFIRMADA) {
            throw new ConflictoException(
                    "No se puede reprogramar una cita en estado " + cita.getEstado());
        }

        LocalDateTime inicioLocal = solicitud.inicio();
        LocalDateTime finLocal = inicioLocal.plusMinutes(cita.getDuracionMin());
        Long barberoId = cita.getBarbero().getId();
        validarHorarioYBloqueos(negocioId, barberoId, inicioLocal, finLocal, ahoraLocal, zona);

        barberoRepository.bloquearPorId(barberoId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Barbero no encontrado"));
        List<Cita> solapadas = citaRepository.buscarSolapadasActivasParaActualizar(
                barberoId,
                ESTADOS_ACTIVOS,
                TiempoNegocio.aUtc(inicioLocal, zona),
                TiempoNegocio.aUtc(finLocal, zona),
                citaId);
        resolverCruce(solapadas, solicitud.fuerzaCruce(), zona);

        LocalDateTime inicioAnterior = TiempoNegocio.aLocal(cita.getInicio(), zona);
        cita.setInicio(TiempoNegocio.aUtc(inicioLocal, zona));
        cita.setFin(TiempoNegocio.aUtc(finLocal, zona));
        cita.setActualizadoEn(ahora);
        Cita guardada = citaRepository.saveAndFlush(cita);

        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("citaId", guardada.getId());
        datos.put("inicioAnterior", inicioAnterior.toString());
        datos.put("inicio", inicioLocal.toString());
        datos.put("fin", finLocal.toString());
        datos.put("estado", guardada.getEstado().name());
        datos.put("forzarCruce", solicitud.fuerzaCruce());
        auditoriaService.registrar(
                negocioId, usuario.getId(), "cita.reprogramar", "cita", guardada.getId(), datos);
        notificacionService.reprogramarRecordatorios(guardada, ahora);

        return CitaDto.desde(guardada, zona, true);
    }

    // ------------------------------------------------------------------ Acciones (dueño)

    @Transactional
    public CitaDto confirmar(UsuarioPrincipal principal, Long citaId) {
        return accionAdmin(principal, citaId, AccionCita.CONFIRMAR, null);
    }

    @Transactional
    public CitaDto avisoNoLlega(UsuarioPrincipal principal, Long citaId) {
        return accionAdmin(principal, citaId, AccionCita.AVISO_NO_LLEGA, null);
    }

    @Transactional
    public CitaDto atender(UsuarioPrincipal principal, Long citaId) {
        return accionAdmin(principal, citaId, AccionCita.ATENDER, null);
    }

    @Transactional
    public CitaDto finalizar(UsuarioPrincipal principal, Long citaId) {
        return accionAdmin(principal, citaId, AccionCita.FINALIZAR, null);
    }

    @Transactional
    public CitaDto noAsistio(UsuarioPrincipal principal, Long citaId) {
        return accionAdmin(principal, citaId, AccionCita.NO_ASISTIO, null);
    }

    @Transactional
    public CitaDto cancelar(UsuarioPrincipal principal, Long citaId, CancelarCitaRequest solicitud) {
        String motivo = solicitud == null ? null : solicitud.motivo();
        return accionAdmin(principal, citaId, AccionCita.CANCELAR, motivo);
    }

    @Transactional
    public CitaDto volverAEspera(UsuarioPrincipal principal, Long citaId) {
        return accionAdmin(principal, citaId, AccionCita.VOLVER_A_ESPERA, null);
    }

    // ------------------------------------------------------------------ Acciones (barbero)

    @Transactional
    public CitaDto confirmarBarbero(UsuarioPrincipal principal, Long citaId) {
        return accionBarbero(principal, citaId, AccionCita.CONFIRMAR);
    }

    @Transactional
    public CitaDto avisoNoLlegaBarbero(UsuarioPrincipal principal, Long citaId) {
        return accionBarbero(principal, citaId, AccionCita.AVISO_NO_LLEGA);
    }

    @Transactional
    public CitaDto atenderBarbero(UsuarioPrincipal principal, Long citaId) {
        return accionBarbero(principal, citaId, AccionCita.ATENDER);
    }

    @Transactional
    public CitaDto finalizarBarbero(UsuarioPrincipal principal, Long citaId) {
        return accionBarbero(principal, citaId, AccionCita.FINALIZAR);
    }

    @Transactional
    public CitaDto noAsistioBarbero(UsuarioPrincipal principal, Long citaId) {
        return accionBarbero(principal, citaId, AccionCita.NO_ASISTIO);
    }

    // ------------------------------------------------------------------ Internos

    private CitaDto accionAdmin(
            UsuarioPrincipal principal, Long citaId, AccionCita accion, String motivo) {
        Usuario usuario = usuarioActual.cargarActivo(principal);
        Cita cita = citaRepository.findByIdConDetalle(citaId, usuario.getNegocio().getId())
                .orElseThrow(() -> new RecursoNoEncontradoException("Cita no encontrada"));
        return ejecutarAccion(usuario, cita, accion, motivo, true);
    }

    private CitaDto accionBarbero(UsuarioPrincipal principal, Long citaId, AccionCita accion) {
        Usuario usuario = usuarioActual.cargarBarberoActivo(principal);
        // Si la cita no existe o es de otro barbero, 404 sin revelar cuál de las dos cosas.
        Cita cita = citaRepository.findByIdConDetalleDeBarbero(
                        citaId, usuario.getNegocio().getId(), usuario.getBarbero().getId())
                .orElseThrow(() -> new RecursoNoEncontradoException("Cita no encontrada"));
        return ejecutarAccion(usuario, cita, accion, null, false);
    }

    private CitaDto ejecutarAccion(
            Usuario usuario, Cita cita, AccionCita accion, String motivo, boolean incluirTelefono) {
        Negocio negocio = usuario.getNegocio();
        ZoneId zona = zona(negocio);
        Instant ahora = ahora();
        EstadoCita estadoAnterior = cita.getEstado();

        switch (accion) {
            case CONFIRMAR -> {
                requerirEstado(estadoAnterior, Set.of(EstadoCita.PENDIENTE), accion);
                if (whatsappProperties.verificacionActiva()
                        && cita.getOrigen() == OrigenCita.PUBLICA
                        && cita.getCliente().getTelefonoVerificadoEn() == null
                        && !cita.getCliente().estaOptOutMensajes()) {
                    throw new ConflictoConCodigoException(
                            "TELEFONO_NO_VERIFICADO",
                            "El cliente debe verificar su teléfono por WhatsApp antes de confirmar la cita.");
                }
                cita.setEstado(EstadoCita.CONFIRMADA);
            }
            case AVISO_NO_LLEGA -> {
                requerirEstado(estadoAnterior, Set.of(EstadoCita.CONFIRMADA), accion);
                cita.setAvisoNoLlegaEn(ahora);
            }
            case ATENDER -> {
                requerirEstado(estadoAnterior, Set.of(EstadoCita.CONFIRMADA), accion);
                cita.setEstado(EstadoCita.EN_ATENCION);
                cita.setInicioAtencionEn(ahora);
            }
            case FINALIZAR -> {
                requerirEstado(estadoAnterior, Set.of(EstadoCita.EN_ATENCION), accion);
                cita.setEstado(EstadoCita.COMPLETADA);
                cita.setCompletadoEn(ahora);
            }
            case NO_ASISTIO -> {
                requerirEstado(estadoAnterior, Set.of(EstadoCita.CONFIRMADA), accion);
                cita.setEstado(EstadoCita.NO_ASISTIO);
                cita.setNoShowEn(ahora);
                cita.getCliente().registrarNoShow(ahora);
            }
            case CANCELAR -> {
                requerirEstado(estadoAnterior, Set.of(EstadoCita.PENDIENTE, EstadoCita.CONFIRMADA), accion);
                cita.setEstado(EstadoCita.CANCELADA);
                cita.setCanceladaEn(ahora);
                String limpio = motivo == null ? null : motivo.trim();
                cita.setMotivoCancelacion(limpio == null || limpio.isEmpty() ? null : limpio);
            }
            case VOLVER_A_ESPERA -> {
                requerirEstado(estadoAnterior, Set.of(EstadoCita.EN_ATENCION), accion);
                cita.setEstado(EstadoCita.CONFIRMADA);
                cita.setInicioAtencionEn(null);
            }
            default -> throw new IllegalStateException("Acción no soportada: " + accion);
        }

        cita.setActualizadoEn(ahora);
        Cita guardada = citaRepository.saveAndFlush(cita);

        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("citaId", guardada.getId());
        datos.put("estadoAnterior", estadoAnterior.name());
        datos.put("estado", guardada.getEstado().name());
        if (accion == AccionCita.AVISO_NO_LLEGA) {
            datos.put("avisoNoLlegaEn", ahora.toString());
        }
        if (accion == AccionCita.CANCELAR && guardada.getMotivoCancelacion() != null) {
            datos.put("motivo", guardada.getMotivoCancelacion());
        }
        if (accion == AccionCita.NO_ASISTIO) {
            datos.put("clienteId", guardada.getCliente().getId());
            datos.put("noShowTotal", guardada.getCliente().getNoShowTotal());
        }
        auditoriaService.registrar(
                negocio.getId(), usuario.getId(), accion.auditoria, "cita", guardada.getId(), datos);

        if (accion == AccionCita.CONFIRMAR) {
            notificacionService.programarAlConfirmar(guardada, ahora);
        } else if (accion == AccionCita.VOLVER_A_ESPERA) {
            notificacionService.reprogramarRecordatorios(guardada, ahora);
        } else if (accion == AccionCita.ATENDER
                || accion == AccionCita.FINALIZAR
                || accion == AccionCita.NO_ASISTIO
                || accion == AccionCita.CANCELAR) {
            notificacionService.cancelarPendientesDeCita(guardada.getId(), ahora);
        }

        if (accion == AccionCita.FINALIZAR) {
            // Mismo transacción que el paso a COMPLETADA: SELLO_CITA (+1) con actor = quien
            // finaliza (dueño o el barbero de su propia cita). Idempotente por UNIQUE(cita_id);
            // si el programa está inactivo no suma.
            selloService.registrarSelloPorCita(negocio, guardada.getCliente(), guardada, usuario, ahora);
        }

        return CitaDto.desde(guardada, zona, incluirTelefono);
    }

    private void requerirEstado(EstadoCita actual, Set<EstadoCita> permitidos, AccionCita accion) {
        if (!permitidos.contains(actual)) {
            throw new ConflictoException(
                    "No se puede " + accion.verbo + " una cita en estado " + actual);
        }
    }

    private void validarHorarioYBloqueos(
            Long negocioId,
            Long barberoId,
            LocalDateTime inicioLocal,
            LocalDateTime finLocal,
            LocalDateTime ahoraLocal,
            ZoneId zona) {
        if (inicioLocal.isBefore(ahoraLocal)) {
            throw new SolicitudInvalidaException("La cita debe iniciar en el futuro");
        }
        if (!finLocal.isAfter(inicioLocal)) {
            throw new SolicitudInvalidaException("La duración del servicio no es válida");
        }

        LocalDate fecha = inicioLocal.toLocalDate();
        int diaIso = fecha.getDayOfWeek().getValue();
        List<IntervaloLocal> negocio = interseccionTramosDelDia(
                tramosNegocio(negocioId), tramosBarbero(negocioId, barberoId), fecha, diaIso);
        boolean cabe = false;
        for (IntervaloLocal tramo : negocio) {
            if (!inicioLocal.isBefore(tramo.inicio()) && !finLocal.isAfter(tramo.fin())) {
                cabe = true;
                break;
            }
        }
        if (!cabe) {
            throw new SolicitudInvalidaException(
                    "La cita está fuera del horario de atención del negocio o del barbero para ese día");
        }

        List<Bloqueo> bloqueos = bloqueoRepository.buscarAplicablesQueSolapan(
                negocioId,
                barberoId,
                TiempoNegocio.aUtc(inicioLocal, zona),
                TiempoNegocio.aUtc(finLocal, zona));
        if (!bloqueos.isEmpty()) {
            throw new SolicitudInvalidaException("La cita se superpone con un bloqueo de la agenda");
        }
    }

    private void resolverCruce(List<Cita> solapadas, boolean forzarCruce, ZoneId zona) {
        if (solapadas.isEmpty()) {
            return;
        }
        List<CruceCitaDto> cruces = new ArrayList<>(solapadas.size());
        boolean todasConAviso = true;
        for (Cita cita : solapadas) {
            if (cita.getEstado() != EstadoCita.CONFIRMADA || cita.getAvisoNoLlegaEn() == null) {
                todasConAviso = false;
            }
            cruces.add(new CruceCitaDto(
                    cita.getId(),
                    cita.getCliente().getNombre(),
                    TiempoNegocio.aLocal(cita.getInicio(), zona),
                    TiempoNegocio.aLocal(cita.getFin(), zona)));
        }
        if (!todasConAviso) {
            throw new CruceCitaException(
                    CruceCitaException.NO_PERMITIDO,
                    "La cita se cruza con otra cita activa del barbero que no tiene aviso de \"aún no llega\"",
                    cruces);
        }
        if (!forzarCruce) {
            throw new CruceCitaException(
                    CruceCitaException.AUN_NO_LLEGA,
                    "La cita se cruza con una cita marcada como \"aún no llega\". Confirma si deseas continuar igual.",
                    cruces);
        }
    }

    private List<LocalDateTime> calcularDisponibilidad(
            Negocio negocio,
            Servicio servicio,
            Barbero barbero,
            LocalDate fecha,
            LocalDateTime ahoraLocal,
            ZoneId zona) {
        Long negocioId = negocio.getId();
        Long barberoId = barbero.getId();
        List<CalculadoraDisponibilidad.Tramo> horarioNegocio = tramosNegocio(negocioId).stream()
                .map(t -> new CalculadoraDisponibilidad.Tramo(t.diaSemana(), t.horaInicio(), t.horaFin()))
                .toList();
        List<CalculadoraDisponibilidad.Tramo> horarioBarbero = tramosBarbero(negocioId, barberoId).stream()
                .map(t -> new CalculadoraDisponibilidad.Tramo(t.diaSemana(), t.horaInicio(), t.horaFin()))
                .toList();
        List<CalculadoraDisponibilidad.Bloqueo> bloqueos = bloqueoRepository
                .findByNegocioIdConBarbero(negocioId).stream()
                .map(b -> new CalculadoraDisponibilidad.Bloqueo(
                        TiempoNegocio.aLocal(b.getInicio(), zona),
                        TiempoNegocio.aLocal(b.getFin(), zona),
                        b.getBarbero() == null ? null : b.getBarbero().getId()))
                .toList();

        Instant desde = inicioDelDiaUtc(fecha, zona);
        Instant hasta = inicioDelDiaUtc(fecha.plusDays(1), zona);
        List<CalculadoraDisponibilidad.Intervalo> ocupados = citaRepository
                .buscarActivasQueSolapan(barberoId, ESTADOS_ACTIVOS, desde, hasta).stream()
                .map(c -> new CalculadoraDisponibilidad.Intervalo(
                        TiempoNegocio.aLocal(c.getInicio(), zona),
                        TiempoNegocio.aLocal(c.getFin(), zona)))
                .toList();

        CalculadoraDisponibilidad.Datos datos = new CalculadoraDisponibilidad.Datos(
                fecha,
                ahoraLocal,
                negocio.getGranularidadMin(),
                0,
                HORIZONTE_ADMIN_DIAS,
                servicio.getDuracionMin(),
                barberoId,
                horarioNegocio,
                horarioBarbero,
                bloqueos,
                ocupados);
        return CalculadoraDisponibilidad.calcular(datos);
    }

    private List<TramoDia> tramosNegocio(Long negocioId) {
        List<TramoDia> tramos = new ArrayList<>();
        for (HorarioNegocio h : horarioNegocioRepository
                .findByNegocioIdOrderByDiaSemanaAscHoraInicioAscIdAsc(negocioId)) {
            tramos.add(new TramoDia(h.getDiaSemana(), h.getHoraInicio(), h.getHoraFin()));
        }
        return tramos;
    }

    private List<TramoDia> tramosBarbero(Long negocioId, Long barberoId) {
        List<TramoDia> tramos = new ArrayList<>();
        for (HorarioBarbero h : horarioBarberoRepository
                .findByNegocioIdAndBarberoIdOrderByDiaSemanaAscHoraInicioAscIdAsc(negocioId, barberoId)) {
            tramos.add(new TramoDia(h.getDiaSemana(), h.getHoraInicio(), h.getHoraFin()));
        }
        return tramos;
    }

    private static List<IntervaloLocal> interseccionTramosDelDia(
            List<TramoDia> negocio, List<TramoDia> barbero, LocalDate fecha, int diaIso) {
        List<IntervaloLocal> resultado = new ArrayList<>();
        for (TramoDia n : negocio) {
            if (n.diaSemana() != diaIso) {
                continue;
            }
            for (TramoDia b : barbero) {
                if (b.diaSemana() != diaIso) {
                    continue;
                }
                LocalDateTime inicio = max(fecha.atTime(n.horaInicio()), fecha.atTime(b.horaInicio()));
                LocalDateTime fin = min(fecha.atTime(n.horaFin()), fecha.atTime(b.horaFin()));
                if (inicio.isBefore(fin)) {
                    resultado.add(new IntervaloLocal(inicio, fin));
                }
            }
        }
        return resultado;
    }

    private RangoDia rangoNegocio(Long negocioId, LocalDate dia) {
        int diaIso = dia.getDayOfWeek().getValue();
        LocalTime minimo = null;
        LocalTime maximo = null;
        for (HorarioNegocio h : horarioNegocioRepository
                .findByNegocioIdOrderByDiaSemanaAscHoraInicioAscIdAsc(negocioId)) {
            if (h.getDiaSemana() != diaIso) {
                continue;
            }
            if (minimo == null || h.getHoraInicio().isBefore(minimo)) {
                minimo = h.getHoraInicio();
            }
            if (maximo == null || h.getHoraFin().isAfter(maximo)) {
                maximo = h.getHoraFin();
            }
        }
        if (minimo == null || maximo == null) {
            return new RangoDia(null, null);
        }
        return new RangoDia(FORMATO_HORA.format(minimo), FORMATO_HORA.format(maximo));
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

    private static Instant inicioDelDiaUtc(LocalDate fecha, ZoneId zona) {
        return TiempoNegocio.aUtc(fecha.atStartOfDay(), zona);
    }

    private static ZoneId zona(Negocio negocio) {
        return TiempoNegocio.zona(negocio.getZonaHoraria());
    }

    private Instant ahora() {
        return reloj.instant().truncatedTo(ChronoUnit.SECONDS);
    }

    private LocalDateTime ahoraLocal(ZoneId zona) {
        return TiempoNegocio.aLocal(ahora(), zona);
    }

    private static LocalDateTime max(LocalDateTime a, LocalDateTime b) {
        return a.isAfter(b) ? a : b;
    }

    private static LocalDateTime min(LocalDateTime a, LocalDateTime b) {
        return a.isBefore(b) ? a : b;
    }
}
