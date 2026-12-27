package pe.terandigital.barberia.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import pe.terandigital.barberia.config.WhatsAppProperties;
import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.model.EstadoCita;
import pe.terandigital.barberia.model.EstadoNotificacion;
import pe.terandigital.barberia.model.Notificacion;
import pe.terandigital.barberia.model.OrigenCita;
import pe.terandigital.barberia.model.TipoNotificacion;
import pe.terandigital.barberia.repository.ClienteRepository;
import pe.terandigital.barberia.repository.NotificacionRepository;
import pe.terandigital.barberia.service.whatsapp.EnvioPlantillaWhatsApp;
import pe.terandigital.barberia.service.whatsapp.ErrorEnvioWhatsAppException;
import pe.terandigital.barberia.service.whatsapp.ProveedorWhatsApp;
import pe.terandigital.barberia.service.whatsapp.ResultadoEnvioWhatsApp;
import pe.terandigital.barberia.util.TiempoNegocio;

/**
 * Outbox y despacho de avisos de WhatsApp de citas.
 *
 * <p>Reglas principales:
 * <ul>
 *   <li>Solo las citas {@code OrigenCita.PUBLICA} generan avisos (las manuales no).</li>
 *   <li>Al confirmar una cita pública se encola {@code CONFIRMACION} para ahora y los
 *       recordatorios {@code RECORDATORIO_24H} (inicio - 24 h) y {@code RECORDATORIO_2H}
 *       (inicio - 2 h) solo si su horario sigue siendo futuro. Claves:
 *       {@code CONFIRMACION:{citaId}}, {@code RECORDATORIO_24H:{citaId}:{inicioEpoch}} y
 *       {@code RECORDATORIO_2H:{citaId}:{inicioEpoch}}.</li>
 *   <li>Reprogramar cancela las notificaciones PENDIENTE de la cita y, si sigue CONFIRMADA,
 *       vuelve a programar los recordatorios; cancelar/cerrar cancela las PENDIENTE.</li>
 *   <li>{@code datos_json} congela las variables de la plantilla:
 *       {@code {"parametrosCuerpo":[...],"parametroBotonUrl":"<gestionToken>"}}. El orden de
 *       {@code parametrosCuerpo} es siempre {@code [nombreCliente, nombreNegocio,
 *       nombreServicio, fechaHoraLocal, nombreBarbero]}, con fecha local del negocio en
 *       formato {@code dd/MM/yyyy HH:mm} (zona horaria del negocio, p. ej. America/Lima).</li>
 *   <li>El despacho reclama lotes de hasta 20 PENDIENTE vencidas en transacción corta
 *       (pasan a ENVIANDO), revalida el estado de la cita/cliente antes de enviar y llama al
 *       proveedor fuera de la transacción. Fallos: reintento a los 5 y 15 minutos y
 *       {@code FALLIDA} al tercero.</li>
 * </ul>
 */
@Service
public class NotificacionService {

    public static final String ACCION_NOTIFICACION_CREADA = "whatsapp.notificacion_creada";
    public static final String ACCION_ENVIADA = "whatsapp.enviada";
    public static final String ACCION_NOTIFICACION_FALLIDA = "whatsapp.notificacion_fallida";
    public static final String ACCION_ESTADO = "whatsapp.estado";
    public static final String ACCION_OPT_OUT = "whatsapp.opt_out";

    public static final int MAX_INTENTOS_ENVIO = 3;
    public static final int TAMANO_LOTE = 20;
    public static final Duration LEASE_ENVIANDO = Duration.ofMinutes(5);
    private static final int TAMANO_LOTE_RESCATE = 20;
    private static final String ERROR_ENVIO_INTERRUMPIDO = "ENVIO_INTERRUMPIDO";
    public static final Duration BACKOFF_PRIMER_FALLO = Duration.ofMinutes(5);
    public static final Duration BACKOFF_SEGUNDO_FALLO = Duration.ofMinutes(15);
    public static final DateTimeFormatter FORMATO_FECHA_HORA =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", Locale.forLanguageTag("es-PE"));

    private static final JsonMapper JSON = new JsonMapper();
    private static final Logger log = LoggerFactory.getLogger(NotificacionService.class);

    private final NotificacionRepository notificacionRepository;
    private final ClienteRepository clienteRepository;
    private final ProveedorWhatsApp proveedor;
    private final WhatsAppProperties propiedades;
    private final AuditoriaService auditoriaService;
    private final Clock reloj;
    private final TransactionTemplate transacciones;

    public NotificacionService(
            NotificacionRepository notificacionRepository,
            ClienteRepository clienteRepository,
            ProveedorWhatsApp proveedor,
            WhatsAppProperties propiedades,
            AuditoriaService auditoriaService,
            PlatformTransactionManager transactionManager,
            Clock reloj) {
        this.notificacionRepository = notificacionRepository;
        this.clienteRepository = clienteRepository;
        this.proveedor = proveedor;
        this.propiedades = propiedades;
        this.auditoriaService = auditoriaService;
        this.transacciones = new TransactionTemplate(transactionManager);
        this.reloj = reloj;
    }

    /** Variables congeladas para una plantilla: parámetros de body en orden + token del botón URL. */
    public record DatosPlantilla(List<String> parametrosCuerpo, String parametroBotonUrl) {
    }

    private record EnvioPreparado(Long id, EnvioPlantillaWhatsApp envio) {
    }

    // ------------------------------------------------------------------ Programación (hooks)

    /**
     * Encola la confirmación y los recordatorios futuros al confirmar una cita pública. Se
     * ejecuta en la misma transacción que la confirmación. Si WhatsApp está deshabilitado, la
     * cita es manual o el cliente está en opt-out no crea nada.
     */
    @Transactional
    public void programarAlConfirmar(Cita cita, Instant ahora) {
        if (!propiedades.activo() || cita == null
                || cita.getOrigen() != OrigenCita.PUBLICA
                || cita.getEstado() != EstadoCita.CONFIRMADA) {
            return;
        }
        Cliente cliente = cita.getCliente();
        if (cliente == null || cliente.estaOptOutMensajes()) {
            return;
        }
        Instant momento = ahora.truncatedTo(ChronoUnit.SECONDS);
        DatosPlantilla datos = datosPara(cita);
        String telefono = cliente.getTelefonoE164();
        String nombreProveedor = proveedorConfigurado();

        crearOReactivar(
                cita,
                TipoNotificacion.CONFIRMACION,
                propiedades.plantillaConfirmacion(),
                telefono,
                datos,
                momento,
                "CONFIRMACION:" + cita.getId(),
                nombreProveedor,
                momento);
        programarRecordatorios(cita, datos, telefono, nombreProveedor, momento);
    }

    /**
     * Hook de reprogramación: cancela todas las notificaciones PENDIENTE de la cita y, si la
     * cita sigue CONFIRMADA (y es pública, WhatsApp está activo y el cliente no está en
     * opt-out), programa los recordatorios para el nuevo inicio.
     */
    @Transactional
    public void reprogramarRecordatorios(Cita cita, Instant ahora) {
        if (cita == null) {
            return;
        }
        Instant momento = ahora.truncatedTo(ChronoUnit.SECONDS);
        cancelarPendientesInterno(cita.getId(), momento);
        if (!propiedades.activo()
                || cita.getOrigen() != OrigenCita.PUBLICA
                || cita.getEstado() != EstadoCita.CONFIRMADA) {
            return;
        }
        Cliente cliente = cita.getCliente();
        if (cliente == null || cliente.estaOptOutMensajes()) {
            return;
        }
        DatosPlantilla datos = datosPara(cita);
        programarRecordatorios(
                cita, datos, cliente.getTelefonoE164(), proveedorConfigurado(), momento);
    }

    /** Cancela las notificaciones PENDIENTE de una cita (reprogramar, cancelar, cerrar, expirar). */
    @Transactional
    public int cancelarPendientesDeCita(Long citaId, Instant ahora) {
        if (citaId == null) {
            return 0;
        }
        return cancelarPendientesInterno(citaId, ahora.truncatedTo(ChronoUnit.SECONDS));
    }

    private void programarRecordatorios(
            Cita cita,
            DatosPlantilla datos,
            String telefono,
            String proveedorNombre,
            Instant ahora) {
        Instant inicio = cita.getInicio();
        programarRecordatorioSiFuturo(
                cita,
                TipoNotificacion.RECORDATORIO_24H,
                propiedades.plantillaRecordatorio24h(),
                inicio.minus(Duration.ofHours(24)),
                telefono,
                datos,
                proveedorNombre,
                ahora);
        programarRecordatorioSiFuturo(
                cita,
                TipoNotificacion.RECORDATORIO_2H,
                propiedades.plantillaRecordatorio2h(),
                inicio.minus(Duration.ofHours(2)),
                telefono,
                datos,
                proveedorNombre,
                ahora);
    }

    private void programarRecordatorioSiFuturo(
            Cita cita,
            TipoNotificacion tipo,
            String plantilla,
            Instant programadoPara,
            String telefono,
            DatosPlantilla datos,
            String proveedorNombre,
            Instant ahora) {
        if (!programadoPara.isAfter(ahora)) {
            return;
        }
        String clave = tipo.name() + ":" + cita.getId() + ":" + cita.getInicio().getEpochSecond();
        crearOReactivar(cita, tipo, plantilla, telefono, datos, programadoPara, clave, proveedorNombre, ahora);
    }

    private void crearOReactivar(
            Cita cita,
            TipoNotificacion tipo,
            String plantilla,
            String telefonoE164,
            DatosPlantilla datos,
            Instant programadoPara,
            String idempotencyKey,
            String proveedorNombre,
            Instant ahora) {
        String datosJson = serializarDatos(datos);
        Optional<Notificacion> existente = notificacionRepository.findByIdempotencyKey(idempotencyKey);
        if (existente.isPresent()) {
            Notificacion notificacion = existente.get();
            if (notificacion.getEstado() == EstadoNotificacion.CANCELADA) {
                notificacion.reactivar(
                        plantilla,
                        propiedades.idioma(),
                        telefonoE164,
                        datosJson,
                        programadoPara,
                        proveedorNombre,
                        ahora);
                notificacionRepository.saveAndFlush(notificacion);
                auditarCreada(notificacion, true);
            }
            return;
        }
        Notificacion nueva = new Notificacion(
                cita.getNegocio(),
                cita,
                cita.getCliente(),
                tipo,
                plantilla,
                propiedades.idioma(),
                telefonoE164,
                datosJson,
                programadoPara,
                EstadoNotificacion.PENDIENTE,
                proveedorNombre,
                idempotencyKey,
                ahora);
        notificacionRepository.saveAndFlush(nueva);
        auditarCreada(nueva, false);
    }

    private int cancelarPendientesInterno(Long citaId, Instant ahora) {
        List<Notificacion> pendientes = notificacionRepository.buscarPorCitaYEstadoParaActualizar(
                citaId, EstadoNotificacion.PENDIENTE);
        if (pendientes.isEmpty()) {
            return 0;
        }
        for (Notificacion notificacion : pendientes) {
            notificacion.setEstado(EstadoNotificacion.CANCELADA);
            notificacion.setActualizadoEn(ahora);
        }
        notificacionRepository.saveAllAndFlush(pendientes);
        return pendientes.size();
    }

    private DatosPlantilla datosPara(Cita cita) {
        ZoneId zona = TiempoNegocio.zona(cita.getNegocio().getZonaHoraria());
        String fechaHoraLocal = TiempoNegocio.aLocal(cita.getInicio(), zona).format(FORMATO_FECHA_HORA);
        List<String> parametros = new ArrayList<>(5);
        parametros.add(cita.getCliente().getNombre());
        parametros.add(cita.getNegocio().getNombre());
        parametros.add(cita.getServicioNombre());
        parametros.add(fechaHoraLocal);
        parametros.add(cita.getBarbero().getNombre());
        return new DatosPlantilla(List.copyOf(parametros), cita.getGestionToken());
    }

    private String proveedorConfigurado() {
        String valor = propiedades.proveedor() == null ? "YCLOUD" : propiedades.proveedor().trim();
        if (valor.isEmpty()) {
            valor = "YCLOUD";
        }
        return valor.toUpperCase(Locale.ROOT);
    }

    private String serializarDatos(DatosPlantilla datos) {
        Map<String, Object> mapa = new LinkedHashMap<>();
        mapa.put("parametrosCuerpo", datos.parametrosCuerpo());
        mapa.put("parametroBotonUrl", datos.parametroBotonUrl());
        return JSON.writeValueAsString(mapa);
    }

    private DatosPlantilla leerDatos(String datosJson) {
        try {
            JsonNode raiz = JSON.readTree(datosJson);
            List<String> parametros = new ArrayList<>();
            JsonNode lista = raiz == null ? null : raiz.get("parametrosCuerpo");
            if (lista != null && lista.isArray()) {
                for (int i = 0; i < lista.size(); i++) {
                    JsonNode valor = lista.get(i);
                    parametros.add(valor == null || valor.isNull() ? "" : valor.asString(""));
                }
            }
            JsonNode boton = raiz == null ? null : raiz.get("parametroBotonUrl");
            String parametroBotonUrl = boton == null || boton.isNull() ? null : boton.asString(null);
            return new DatosPlantilla(List.copyOf(parametros), parametroBotonUrl);
        } catch (RuntimeException ex) {
            throw new IllegalStateException("datos_json de la notificación no es válido");
        }
    }

    // ------------------------------------------------------------------ Opt-out

    /**
     * Marca opt-out en todos los clientes con ese teléfono (si aún no lo estaban) y cancela
     * sus notificaciones PENDIENTE. Devuelve la cantidad de notificaciones canceladas.
     */
    @Transactional
    public int registrarOptOutPorTelefono(String telefonoE164, Instant ahora) {
        if (telefonoE164 == null || telefonoE164.isBlank()) {
            return 0;
        }
        List<Cliente> clientes = clienteRepository.buscarPorTelefonoParaOptOut(telefonoE164);
        if (clientes.isEmpty()) {
            return 0;
        }
        Instant momento = ahora.truncatedTo(ChronoUnit.SECONDS);
        int totalCanceladas = 0;
        for (Cliente cliente : clientes) {
            boolean nuevoOptOut = !cliente.estaOptOutMensajes();
            List<Notificacion> pendientes = notificacionRepository
                    .buscarPendientesPorClienteOTelefonoParaActualizar(
                            EstadoNotificacion.PENDIENTE, cliente.getId(), telefonoE164);
            int canceladas = pendientes.size();
            if (canceladas > 0) {
                for (Notificacion notificacion : pendientes) {
                    notificacion.setEstado(EstadoNotificacion.CANCELADA);
                    notificacion.setActualizadoEn(momento);
                }
                notificacionRepository.saveAllAndFlush(pendientes);
            }
            totalCanceladas += canceladas;
            if (nuevoOptOut) {
                cliente.marcarOptOutMensajes(momento);
                clienteRepository.saveAndFlush(cliente);
                Map<String, Object> datos = new LinkedHashMap<>();
                datos.put("notificacionesCanceladas", canceladas);
                auditoriaService.registrar(
                        cliente.getNegocio().getId(),
                        null,
                        ACCION_OPT_OUT,
                        "cliente",
                        cliente.getId(),
                        datos);
            }
        }
        return totalCanceladas;
    }

    // ------------------------------------------------------------------ Despacho

    /**
     * Despacha las notificaciones PENDIENTE vencidas en lotes de hasta 20. Devuelve la cantidad
     * de notificaciones procesadas (enviadas, canceladas o fallidas).
     */
    public int despacharPendientes() {
        return despacharPendientes(reloj.instant().truncatedTo(ChronoUnit.SECONDS));
    }

    public int despacharPendientes(Instant ahora) {
        if (ahora == null) {
            throw new IllegalArgumentException("El instante es obligatorio");
        }
        Instant momento = ahora.truncatedTo(ChronoUnit.SECONDS);
        transacciones.executeWithoutResult(status -> recuperarEnviandoAtascadas(momento));
        int procesadas = 0;
        int iteraciones = 0;
        while (iteraciones < 100) {
            iteraciones++;
            List<Long> ids = transacciones.execute(status -> reclamarLote(momento));
            if (ids == null || ids.isEmpty()) {
                break;
            }
            for (Long id : ids) {
                procesarUna(id, momento);
                procesadas++;
            }
        }
        return procesadas;
    }

    /** Rescata ENVIANDO con lease vencido como intento fallido (vuelve a PENDIENTE o pasa a FALLIDA). */
    private void recuperarEnviandoAtascadas(Instant ahora) {
        List<Notificacion> atascadas = notificacionRepository.buscarEnviandoAtascadasParaActualizar(
                EstadoNotificacion.ENVIANDO, ahora.minus(LEASE_ENVIANDO), PageRequest.of(0, TAMANO_LOTE_RESCATE));
        for (Notificacion notificacion : atascadas) {
            int intentos = notificacion.getIntentos() + 1;
            notificacion.setIntentos(intentos);
            notificacion.setError(ERROR_ENVIO_INTERRUMPIDO);
            notificacion.setActualizadoEn(ahora);
            if (intentos < MAX_INTENTOS_ENVIO) {
                notificacion.setEstado(EstadoNotificacion.PENDIENTE);
                notificacion.setProgramadoPara(ahora);
            } else {
                notificacion.setEstado(EstadoNotificacion.FALLIDA);
            }
            notificacionRepository.saveAndFlush(notificacion);
            auditarFallo(notificacion, intentos, ERROR_ENVIO_INTERRUMPIDO);
        }
    }

    private void auditarFallo(Notificacion n, int intentos, String error) {
        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("notificacionId", n.getId());
        datos.put("citaId", n.getCita() == null ? null : n.getCita().getId());
        datos.put("tipo", n.getTipo().name());
        datos.put("intentos", intentos);
        datos.put("estado", n.getEstado().name());
        datos.put("error", error);
        auditoriaService.registrar(
                n.getNegocio().getId(), null, ACCION_NOTIFICACION_FALLIDA, "notificacion", n.getId(), datos);
    }

    private List<Long> reclamarLote(Instant ahora) {
        List<Notificacion> lote = notificacionRepository.buscarPendientesParaReclamar(
                EstadoNotificacion.PENDIENTE, ahora, PageRequest.of(0, TAMANO_LOTE));
        if (lote.isEmpty()) {
            return List.of();
        }
        for (Notificacion notificacion : lote) {
            notificacion.setEstado(EstadoNotificacion.ENVIANDO);
            notificacion.setActualizadoEn(ahora);
        }
        notificacionRepository.saveAllAndFlush(lote);
        return lote.stream().map(Notificacion::getId).toList();
    }

    private void procesarUna(Long id, Instant ahora) {
        EnvioPreparado preparado;
        try {
            preparado = transacciones.execute(status -> prepararEnvio(id, ahora));
        } catch (RuntimeException ex) {
            registrarFallo(id, ahora, ex);
            return;
        }
        if (preparado == null) {
            return;
        }

        ResultadoEnvioWhatsApp resultado;
        try {
            resultado = proveedor.enviarPlantilla(preparado.envio());
            if (resultado == null) {
                throw new ErrorEnvioWhatsAppException(
                        "RESPUESTA_INVALIDA", "Respuesta vacía del proveedor");
            }
        } catch (RuntimeException ex) {
            registrarFallo(id, ahora, ex);
            return;
        }

        try {
            transacciones.executeWithoutResult(status -> registrarExito(preparado.id(), ahora, resultado));
        } catch (RuntimeException ex) {
            log.warn("No se pudo guardar el resultado del envío de la notificación {}: {}",
                    preparado.id(), ex.getClass().getSimpleName());
        }
    }

    private EnvioPreparado prepararEnvio(Long id, Instant ahora) {
        Notificacion notificacion = notificacionRepository.findById(id).orElse(null);
        if (notificacion == null || notificacion.getEstado() != EstadoNotificacion.ENVIANDO) {
            return null;
        }
        if (!propiedades.activo()) {
            cancelarEnPreparacion(notificacion, ahora);
            return null;
        }
        Cliente cliente = notificacion.getCliente();
        if (cliente == null || cliente.estaOptOutMensajes()) {
            cancelarEnPreparacion(notificacion, ahora);
            return null;
        }
        Cita cita = notificacion.getCita();
        if (cita != null) {
            if (cita.getEstado() != EstadoCita.CONFIRMADA || !cita.getInicio().isAfter(ahora)) {
                cancelarEnPreparacion(notificacion, ahora);
                return null;
            }
        }
        DatosPlantilla datos = leerDatos(notificacion.getDatosJson());
        EnvioPlantillaWhatsApp envio = new EnvioPlantillaWhatsApp(
                notificacion.getTelefonoE164(),
                notificacion.getPlantilla(),
                datos.parametrosCuerpo(),
                datos.parametroBotonUrl(),
                "notif-" + notificacion.getId(),
                false);
        return new EnvioPreparado(notificacion.getId(), envio);
    }

    private void cancelarEnPreparacion(Notificacion notificacion, Instant ahora) {
        notificacion.setEstado(EstadoNotificacion.CANCELADA);
        notificacion.setActualizadoEn(ahora);
        notificacionRepository.saveAndFlush(notificacion);
    }

    private void registrarExito(Long id, Instant ahora, ResultadoEnvioWhatsApp resultado) {
        Notificacion notificacion = notificacionRepository.findById(id).orElse(null);
        if (notificacion == null || notificacion.getEstado() != EstadoNotificacion.ENVIANDO) {
            return;
        }
        notificacion.setEstado(EstadoNotificacion.ENVIADA);
        notificacion.setProveedorMessageId(resultado.id());
        notificacion.setWamid(resultado.wamid());
        notificacion.setEnviadoEn(ahora);
        notificacion.setError(null);
        notificacion.setActualizadoEn(ahora);
        notificacionRepository.saveAndFlush(notificacion);

        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("notificacionId", notificacion.getId());
        datos.put("citaId", notificacion.getCita() == null ? null : notificacion.getCita().getId());
        datos.put("tipo", notificacion.getTipo().name());
        datos.put("plantilla", notificacion.getPlantilla());
        auditoriaService.registrar(
                notificacion.getNegocio().getId(),
                null,
                ACCION_ENVIADA,
                "notificacion",
                notificacion.getId(),
                datos);
    }

    private void registrarFallo(Long id, Instant ahora, RuntimeException ex) {
        String error = truncar(errorSeguro(ex), 500);
        try {
            transacciones.executeWithoutResult(status -> {
                Notificacion notificacion = notificacionRepository.findById(id).orElse(null);
                if (notificacion == null || notificacion.getEstado() != EstadoNotificacion.ENVIANDO) {
                    return;
                }
                int intentos = notificacion.getIntentos() + 1;
                notificacion.setIntentos(intentos);
                notificacion.setError(error);
                notificacion.setActualizadoEn(ahora);
                if (intentos < MAX_INTENTOS_ENVIO) {
                    notificacion.setEstado(EstadoNotificacion.PENDIENTE);
                    notificacion.setProgramadoPara(ahora.plus(backoffParaIntento(intentos)));
                } else {
                    notificacion.setEstado(EstadoNotificacion.FALLIDA);
                }
                notificacionRepository.saveAndFlush(notificacion);
                auditarFallo(notificacion, intentos, error);
            });
        } catch (RuntimeException errorRegistro) {
            log.warn("No se pudo registrar el fallo de la notificación {}: {}",
                    id, errorRegistro.getClass().getSimpleName());
        }
    }

    /** Backoff tras fallo del proveedor: 5 min para el primer intento fallido y 15 min para el segundo. */
    public static Duration backoffParaIntento(int intentoFallido) {
        if (intentoFallido <= 1) {
            return BACKOFF_PRIMER_FALLO;
        }
        return BACKOFF_SEGUNDO_FALLO;
    }

    private static String errorSeguro(RuntimeException ex) {
        if (ex instanceof ErrorEnvioWhatsAppException error) {
            if (error.getMessage() != null && !error.getMessage().isBlank()) {
                return error.getMessage();
            }
            return error.getMotivo() == null || error.getMotivo().isBlank()
                    ? "ERROR_ENVIO"
                    : error.getMotivo();
        }
        return ex.getClass().getSimpleName();
    }

    private static String truncar(String valor, int maximo) {
        if (valor == null) {
            return null;
        }
        return valor.length() > maximo ? valor.substring(0, maximo) : valor;
    }

    private void auditarCreada(Notificacion notificacion, boolean reactivada) {
        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("notificacionId", notificacion.getId());
        datos.put("citaId", notificacion.getCita() == null ? null : notificacion.getCita().getId());
        datos.put("tipo", notificacion.getTipo().name());
        datos.put("plantilla", notificacion.getPlantilla());
        datos.put("programadoPara", notificacion.getProgramadoPara().toString());
        datos.put("reactivada", reactivada);
        auditoriaService.registrar(
                notificacion.getNegocio().getId(),
                null,
                ACCION_NOTIFICACION_CREADA,
                "notificacion",
                notificacion.getId(),
                datos);
    }
}
