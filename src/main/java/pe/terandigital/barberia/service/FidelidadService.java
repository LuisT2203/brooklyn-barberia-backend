package pe.terandigital.barberia.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.terandigital.barberia.security.UsuarioPrincipal;
import pe.terandigital.barberia.repository.CitaRepository;
import pe.terandigital.barberia.model.EstadoCita;
import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.repository.ClienteRepository;
import pe.terandigital.barberia.exception.SolicitudInvalidaException;
import pe.terandigital.barberia.model.Usuario;

import pe.terandigital.barberia.dto.FidelidadConfigRequest;
import pe.terandigital.barberia.dto.FidelidadConfigResponse;
import pe.terandigital.barberia.dto.TarjetasAdminResponse;
import pe.terandigital.barberia.model.TarjetaFidelidad;
import pe.terandigital.barberia.repository.EventoSelloRepository;
import pe.terandigital.barberia.repository.TarjetaFidelidadRepository;
/**
 * Configuración de la tarjeta de fidelidad y listas del panel del dueño (RF-FI-01/05, CU-17).
 * El saldo de cada cliente es siempre SUM(delta) de evento_sello: cambiar sellos_requeridos no
 * recalcula el historial, solo cambia la marca de "Premio listo" (saldo >= sellos_requeridos).
 */
@Service
public class FidelidadService {

    /** Ventana de inactividad de las listas del panel: sin cita ni sello en los últimos 60 días. */
    public static final int DIAS_INACTIVIDAD = 60;

    /** Estados de cita que no cuentan como actividad para la lista de inactivos. */
    private static final List<EstadoCita> ESTADOS_SIN_ACTIVIDAD =
            List.of(EstadoCita.CANCELADA, EstadoCita.EXPIRADA);

    public enum FiltroTarjetas {
        PREMIO_LISTO("premio_listo"),
        A_UN_SELLO("a_un_sello"),
        INACTIVOS("inactivos"),
        TODOS("todos");

        private final String codigo;

        FiltroTarjetas(String codigo) {
            this.codigo = codigo;
        }

        public String getCodigo() {
            return codigo;
        }

        public static FiltroTarjetas parse(String valor) {
            if (valor == null || valor.isBlank()) {
                return TODOS;
            }
            String normalizado = valor.trim().toLowerCase(Locale.ROOT);
            for (FiltroTarjetas filtro : values()) {
                if (filtro.codigo.equals(normalizado)) {
                    return filtro;
                }
            }
            throw new SolicitudInvalidaException(
                    "Filtro inválido: usa premio_listo, a_un_sello, inactivos o todos");
        }
    }

    /** Vista inmutable de la configuración vigente (con valores por defecto si aún no existe fila). */
    public record ConfiguracionVigente(String nombre, int sellosRequeridos, String premio, boolean activa) {

        public static ConfiguracionVigente desde(TarjetaFidelidad config) {
            return new ConfiguracionVigente(
                    config.getNombre(), config.getSellosRequeridos(), config.getPremio(), config.isActiva());
        }

        public static ConfiguracionVigente porDefecto() {
            return new ConfiguracionVigente(
                    TarjetaFidelidad.NOMBRE_POR_DEFECTO,
                    TarjetaFidelidad.SELLOS_POR_DEFECTO,
                    TarjetaFidelidad.PREMIO_POR_DEFECTO,
                    true);
        }
    }

    private final TarjetaFidelidadRepository tarjetaRepository;
    private final ClienteRepository clienteRepository;
    private final CitaRepository citaRepository;
    private final EventoSelloRepository eventoRepository;
    private final AuditoriaService auditoriaService;
    private final UsuarioActualService usuarioActual;
    private final JdbcTemplate jdbcTemplate;
    private final Clock reloj;

    public FidelidadService(
            TarjetaFidelidadRepository tarjetaRepository,
            ClienteRepository clienteRepository,
            CitaRepository citaRepository,
            EventoSelloRepository eventoRepository,
            AuditoriaService auditoriaService,
            UsuarioActualService usuarioActual,
            JdbcTemplate jdbcTemplate,
            Clock reloj) {
        this.tarjetaRepository = tarjetaRepository;
        this.clienteRepository = clienteRepository;
        this.citaRepository = citaRepository;
        this.eventoRepository = eventoRepository;
        this.auditoriaService = auditoriaService;
        this.usuarioActual = usuarioActual;
        this.jdbcTemplate = jdbcTemplate;
        this.reloj = reloj;
    }

    // ------------------------------------------------------------------ Configuración

    /**
     * Devuelve la configuración del negocio y la crea con valores por defecto si todavía no
     * existe (INSERT IGNORE + relectura: seguro ante carreras). Se une a la transacción actual.
     */
    @Transactional
    public TarjetaFidelidad configDeNegocio(Long negocioId) {
        return tarjetaRepository.findByNegocioId(negocioId).orElseGet(() -> {
            Instant ahora = ahora();
            LocalDateTime ahoraUtc = LocalDateTime.ofInstant(ahora, ZoneOffset.UTC);
            jdbcTemplate.update(
                    """
                    INSERT IGNORE INTO tarjeta_fidelidad
                        (negocio_id, nombre, sellos_requeridos, premio, activa, creado_en, actualizado_en)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """,
                    negocioId,
                    TarjetaFidelidad.NOMBRE_POR_DEFECTO,
                    TarjetaFidelidad.SELLOS_POR_DEFECTO,
                    TarjetaFidelidad.PREMIO_POR_DEFECTO,
                    true,
                    ahoraUtc,
                    ahoraUtc);
            return tarjetaRepository.findByNegocioId(negocioId)
                    .orElseThrow(() -> new IllegalStateException(
                            "No se pudo crear la configuración de fidelidad del negocio " + negocioId));
        });
    }

    /** Configuración vigente en modo lectura (valores por defecto si no existe fila). */
    @Transactional(readOnly = true)
    public ConfiguracionVigente configuracionVigente(Long negocioId) {
        return tarjetaRepository.findByNegocioId(negocioId)
                .map(ConfiguracionVigente::desde)
                .orElseGet(ConfiguracionVigente::porDefecto);
    }

    @Transactional
    public FidelidadConfigResponse obtenerConfig(UsuarioPrincipal principal) {
        Usuario usuario = usuarioActual.cargarActivo(principal);
        TarjetaFidelidad config = configDeNegocio(usuario.getNegocio().getId());
        return FidelidadConfigResponse.desde(config);
    }

    @Transactional
    public FidelidadConfigResponse actualizarConfig(UsuarioPrincipal principal, FidelidadConfigRequest solicitud) {
        Usuario usuario = usuarioActual.cargarActivo(principal);
        if (solicitud == null) {
            throw new SolicitudInvalidaException("Solicitud inválida");
        }
        String nombre = normalizarTexto(solicitud.nombre(), "El nombre de la tarjeta es obligatorio", 120,
                "El nombre de la tarjeta no puede superar 120 caracteres");
        String premio = normalizarTexto(solicitud.premio(), "El premio es obligatorio", 160,
                "El premio no puede superar 160 caracteres");
        Integer sellos = solicitud.sellosRequeridos();
        if (sellos == null || sellos < TarjetaFidelidad.SELLOS_MIN || sellos > TarjetaFidelidad.SELLOS_MAX) {
            throw new SolicitudInvalidaException("Los sellos requeridos deben estar entre 2 y 20");
        }
        if (solicitud.activa() == null) {
            throw new SolicitudInvalidaException("Indica si el programa está activo");
        }

        Long negocioId = usuario.getNegocio().getId();
        TarjetaFidelidad config = configDeNegocio(negocioId);
        int sellosAnteriores = config.getSellosRequeridos();
        Instant ahora = ahora();
        config.setNombre(nombre);
        config.setSellosRequeridos(sellos);
        config.setPremio(premio);
        config.setActiva(solicitud.activa());
        config.setActualizadoEn(ahora);
        TarjetaFidelidad guardada = tarjetaRepository.saveAndFlush(config);

        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("nombre", guardada.getNombre());
        datos.put("sellosRequeridos", guardada.getSellosRequeridos());
        datos.put("sellosRequeridosAnterior", sellosAnteriores);
        datos.put("premio", guardada.getPremio());
        datos.put("activa", guardada.isActiva());
        auditoriaService.registrar(
                negocioId, usuario.getId(), "fidelidad.configurar", "tarjeta_fidelidad",
                guardada.getId(), datos);

        return FidelidadConfigResponse.desde(guardada);
    }

    // ------------------------------------------------------------------ Listas del panel

    /**
     * Lista de tarjetas del negocio con contadores para todos los filtros.
     *
     * <p>Criterio de "inactivo": última actividad anterior a hace 60 días. La última actividad
     * es la fecha más reciente entre el alta del cliente, el inicio de sus citas no canceladas
     * ni expiradas y la fecha de su último evento de sello. Un cliente recién creado sin
     * movimientos no aparece como inactivo hasta cumplir 60 días desde su alta.
     */
    @Transactional(readOnly = true)
    public TarjetasAdminResponse listarTarjetas(UsuarioPrincipal principal, String filtroSolicitado) {
        Usuario usuario = usuarioActual.cargarActivo(principal);
        Long negocioId = usuario.getNegocio().getId();
        FiltroTarjetas filtro = FiltroTarjetas.parse(filtroSolicitado);
        ConfiguracionVigente config = configuracionVigente(negocioId);
        int requeridos = config.sellosRequeridos();

        List<Cliente> clientes = clienteRepository.listarTodosPorNegocio(negocioId);
        Map<Long, Integer> saldos = new HashMap<>();
        if (!clientes.isEmpty()) {
            List<Long> ids = clientes.stream().map(Cliente::getId).toList();
            for (Object[] fila : eventoRepository.sumarDeltaPorClientes(ids)) {
                saldos.put((Long) fila[0], ((Number) fila[1]).intValue());
            }
        }
        Map<Long, Instant> ultimaCita = new HashMap<>();
        for (Object[] fila : citaRepository.ultimaCitaPorCliente(negocioId, ESTADOS_SIN_ACTIVIDAD)) {
            ultimaCita.put((Long) fila[0], (Instant) fila[1]);
        }
        Map<Long, Instant> ultimoSello = new HashMap<>();
        for (Object[] fila : eventoRepository.ultimoEventoPorCliente(negocioId)) {
            ultimoSello.put((Long) fila[0], (Instant) fila[1]);
        }

        Instant limite = ahora().minus(Duration.ofDays(DIAS_INACTIVIDAD));
        List<TarjetasAdminResponse.TarjetaClienteAdmin> todas = new ArrayList<>(clientes.size());
        for (Cliente cliente : clientes) {
            int saldo = Math.max(0, saldos.getOrDefault(cliente.getId(), 0));
            boolean premioListo = saldo >= requeridos;
            Instant ultimaActividad = cliente.getCreadoEn();
            ultimaActividad = maximo(ultimaActividad, ultimaCita.get(cliente.getId()));
            ultimaActividad = maximo(ultimaActividad, ultimoSello.get(cliente.getId()));
            boolean inactivo = ultimaActividad != null && ultimaActividad.isBefore(limite);
            todas.add(new TarjetasAdminResponse.TarjetaClienteAdmin(
                    cliente.getId(),
                    cliente.getNombre(),
                    cliente.getTelefonoE164(),
                    saldo,
                    requeridos,
                    config.premio(),
                    premioListo,
                    config.activa(),
                    cliente.estaBloqueado(),
                    inactivo,
                    cliente.getTarjetaCodigo()));
        }

        int premioListoTotal = 0;
        int aUnSelloTotal = 0;
        int inactivosTotal = 0;
        List<TarjetasAdminResponse.TarjetaClienteAdmin> filtradas = new ArrayList<>();
        for (TarjetasAdminResponse.TarjetaClienteAdmin tarjeta : todas) {
            if (tarjeta.premioListo()) {
                premioListoTotal++;
            }
            if (tarjeta.sellosActuales() == requeridos - 1) {
                aUnSelloTotal++;
            }
            if (tarjeta.inactivo()) {
                inactivosTotal++;
            }
            boolean incluir = switch (filtro) {
                case PREMIO_LISTO -> tarjeta.premioListo();
                case A_UN_SELLO -> tarjeta.sellosActuales() == requeridos - 1;
                case INACTIVOS -> tarjeta.inactivo();
                case TODOS -> true;
            };
            if (incluir) {
                filtradas.add(tarjeta);
            }
        }

        TarjetasAdminResponse.Contadores contadores = new TarjetasAdminResponse.Contadores(
                todas.size(), premioListoTotal, aUnSelloTotal, inactivosTotal);
        return new TarjetasAdminResponse(filtro.getCodigo(), contadores, filtradas);
    }

    // ------------------------------------------------------------------ Internos

    private static Instant maximo(Instant actual, Instant candidato) {
        if (candidato == null) {
            return actual;
        }
        if (actual == null || candidato.isAfter(actual)) {
            return candidato;
        }
        return actual;
    }

    private static String normalizarTexto(String valor, String mensajeObligatorio, int maximo, String mensajeLargo) {
        if (valor == null) {
            throw new SolicitudInvalidaException(mensajeObligatorio);
        }
        String limpio = valor.trim().replaceAll("\\s+", " ");
        if (limpio.isEmpty()) {
            throw new SolicitudInvalidaException(mensajeObligatorio);
        }
        if (limpio.length() > maximo) {
            throw new SolicitudInvalidaException(mensajeLargo);
        }
        return limpio;
    }

    private Instant ahora() {
        return reloj.instant().truncatedTo(ChronoUnit.SECONDS);
    }
}
