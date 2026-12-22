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

import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import pe.terandigital.barberia.util.TiempoNegocio;
import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.repository.CitaRepository;
import pe.terandigital.barberia.model.EstadoCita;
import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.repository.ClienteRepository;
import pe.terandigital.barberia.validation.TelefonoPeru;
import pe.terandigital.barberia.exception.ConflictoConCodigoException;
import pe.terandigital.barberia.exception.RecursoNoEncontradoException;
import pe.terandigital.barberia.exception.SolicitudInvalidaException;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.exception.NegocioNoEncontradoException;
import pe.terandigital.barberia.repository.NegocioRepository;
import pe.terandigital.barberia.config.LimitesPublicos;

import pe.terandigital.barberia.dto.QuieroMiTarjetaRequest;
import pe.terandigital.barberia.dto.QuieroMiTarjetaResponse;
import pe.terandigital.barberia.dto.TarjetaPublicaResponse;
import pe.terandigital.barberia.model.TarjetaFidelidad;
import pe.terandigital.barberia.util.NombreCorto;
/**
 * Tarjeta pública ("Mi tarjeta", CU-03) y alta desde "Quiero mi tarjeta" (CU-04, RF-PU-06/08):
 * <ul>
 *   <li>GET por token: solo datos mínimos para pintar la tarjeta y la próxima cita. Nunca
 *       teléfono del cliente, IDs internos, email ni otros clientes. Token inválido o rotado →
 *       404 genérico "Enlace no válido".</li>
 *   <li>POST por slug: teléfono nuevo → crea cliente (acepta_datos_en = ahora, token/código
 *       generados) y devuelve 201 con tarjetaToken; teléfono existente o bloqueado → 200
 *       genérico sin token ni datos. La carrera de dos altas con el mismo teléfono se resuelve
 *       con INSERT IGNORE sobre uk_cliente_negocio_telefono: solo una crea y la otra recibe el
 *       mensaje genérico. Límites por IP y por teléfono con LimitesPublicos.</li>
 * </ul>
 */
@Service
public class TarjetaPublicaService {

    public static final String MENSAJE_TOKEN_INVALIDO = "Enlace no válido";
    public static final String MENSAJE_GENERICO =
            "Si ese número ya tiene tarjeta, pídele al negocio que te comparta el enlace.";
    public static final String MENSAJE_CREADA =
            "¡Listo! Tu tarjeta está activa. Guárdala en este dispositivo.";
    public static final String MENSAJE_FIDELIDAD_INACTIVA =
            "El programa de fidelidad está inactivo por ahora.";

    private static final List<EstadoCita> ESTADOS_PROXIMA_CITA =
            List.of(EstadoCita.PENDIENTE, EstadoCita.CONFIRMADA);

    private static final String SQL_INSERTAR_CLIENTE = """
            INSERT IGNORE INTO cliente
                (negocio_id, telefono_e164, nombre, bloqueado_en, acepta_datos_en, no_show_total,
                 tarjeta_token, tarjeta_codigo, creado_en, actualizado_en)
            VALUES (?, ?, ?, NULL, ?, 0, ?, ?, ?, ?)
            """;

    private final NegocioRepository negocioRepository;
    private final ClienteRepository clienteRepository;
    private final CitaRepository citaRepository;
    private final FidelidadService fidelidadService;
    private final SelloService selloService;
    private final TarjetaCredencialService credencialService;
    private final LimitesPublicos limites;
    private final AuditoriaService auditoriaService;
    private final JdbcTemplate jdbcTemplate;
    private final Clock reloj;

    public TarjetaPublicaService(
            NegocioRepository negocioRepository,
            ClienteRepository clienteRepository,
            CitaRepository citaRepository,
            FidelidadService fidelidadService,
            SelloService selloService,
            TarjetaCredencialService credencialService,
            LimitesPublicos limites,
            AuditoriaService auditoriaService,
            JdbcTemplate jdbcTemplate,
            Clock reloj) {
        this.negocioRepository = negocioRepository;
        this.clienteRepository = clienteRepository;
        this.citaRepository = citaRepository;
        this.fidelidadService = fidelidadService;
        this.selloService = selloService;
        this.credencialService = credencialService;
        this.limites = limites;
        this.auditoriaService = auditoriaService;
        this.jdbcTemplate = jdbcTemplate;
        this.reloj = reloj;
    }

    // ------------------------------------------------------------------ Mi tarjeta (GET)

    @Transactional(readOnly = true)
    public TarjetaPublicaResponse obtenerTarjeta(String token, String ip) {
        limites.exigirConsulta(ip);
        if (token == null || token.isBlank()) {
            throw new RecursoNoEncontradoException(MENSAJE_TOKEN_INVALIDO);
        }
        Cliente cliente = clienteRepository.buscarPorTarjetaTokenConNegocio(token.trim())
                .orElseThrow(() -> new RecursoNoEncontradoException(MENSAJE_TOKEN_INVALIDO));
        Negocio negocio = cliente.getNegocio();
        Long negocioId = negocio.getId();
        ZoneId zona = TiempoNegocio.zona(negocio.getZonaHoraria());
        Instant ahora = ahora();

        SelloService.ResumenTarjeta resumen = selloService.resumenTarjeta(negocioId, cliente.getId());
        List<Cita> proximas = citaRepository.proximasCitasDeCliente(
                cliente.getId(), negocioId, ESTADOS_PROXIMA_CITA, ahora, PageRequest.of(0, 1));
        TarjetaPublicaResponse.ProximaCitaDto proxima = proximas.isEmpty()
                ? null
                : proximaCitaDto(proximas.get(0), zona);

        return new TarjetaPublicaResponse(
                new TarjetaPublicaResponse.NegocioMarcaDto(
                        negocio.getSlug(),
                        negocio.getNombre(),
                        negocio.getLogoUrl(),
                        negocio.getColorMarca(),
                        negocio.getTelefono()),
                resumen.tarjetaNombre(),
                NombreCorto.abreviar(cliente.getNombre()),
                cliente.getTarjetaCodigo(),
                resumen.sellosActuales(),
                resumen.sellosRequeridos(),
                resumen.premio(),
                resumen.premioListo(),
                resumen.programaActivo(),
                proxima);
    }

    private static TarjetaPublicaResponse.ProximaCitaDto proximaCitaDto(Cita cita, ZoneId zona) {
        return new TarjetaPublicaResponse.ProximaCitaDto(
                TiempoNegocio.aLocal(cita.getInicio(), zona),
                TiempoNegocio.aLocal(cita.getFin(), zona),
                cita.getServicioNombre(),
                cita.getBarbero().getNombre(),
                cita.getGestionToken(),
                cita.getEstado());
    }

    // ------------------------------------------------------------------ Quiero mi tarjeta (POST)

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public QuieroMiTarjetaResponse crearDesdePaginaPublica(
            String slug, QuieroMiTarjetaRequest solicitud, String ip) {
        limites.exigirTarjetaIp(ip);
        if (solicitud == null) {
            throw new SolicitudInvalidaException("Solicitud inválida");
        }
        String nombre = normalizarNombre(solicitud.nombre());
        String telefono = TelefonoPeru.normalizar(solicitud.telefono());
        if (!Boolean.TRUE.equals(solicitud.aceptaDatos())) {
            throw new SolicitudInvalidaException(
                    "Debes aceptar el uso de tus datos personales para crear tu tarjeta");
        }
        Negocio negocio = cargarNegocio(slug);
        Long negocioId = negocio.getId();
        TarjetaFidelidad config = fidelidadService.configDeNegocio(negocioId);
        if (!config.isActiva()) {
            throw new ConflictoConCodigoException("FIDELIDAD_INACTIVA", MENSAJE_FIDELIDAD_INACTIVA);
        }
        limites.exigirTarjetaTelefono(telefono);

        // Si el teléfono ya existe (aunque esté bloqueado) se responde siempre lo mismo y sin datos.
        if (clienteRepository.findByNegocioIdAndTelefonoE164(negocioId, telefono).isPresent()) {
            return respuestaGenerica();
        }

        TarjetaCredencialService.Credenciales credenciales = credencialService.generarPara(negocioId);
        Instant ahora = ahora();
        LocalDateTime ahoraUtc = LocalDateTime.ofInstant(ahora, ZoneOffset.UTC);
        int filas = jdbcTemplate.update(
                SQL_INSERTAR_CLIENTE,
                negocioId,
                telefono,
                nombre,
                ahoraUtc,
                credenciales.token(),
                credenciales.codigo(),
                ahoraUtc,
                ahoraUtc);
        if (filas == 0) {
            // Carrera con otra alta simultánea del mismo teléfono: no se duplica ni se revela nada.
            return respuestaGenerica();
        }
        Long clienteId = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);

        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("clienteId", clienteId);
        datos.put("origen", "QUIERO_MI_TARJETA");
        auditoriaService.registrar(
                negocioId, null, "tarjeta.crear_publica", "cliente", clienteId, datos);

        return new QuieroMiTarjetaResponse(credenciales.token(), MENSAJE_CREADA);
    }

    private static QuieroMiTarjetaResponse respuestaGenerica() {
        return new QuieroMiTarjetaResponse(null, MENSAJE_GENERICO);
    }

    private Negocio cargarNegocio(String slug) {
        if (slug == null || slug.isBlank()) {
            throw new NegocioNoEncontradoException();
        }
        return negocioRepository.findBySlug(slug)
                .orElseThrow(NegocioNoEncontradoException::new);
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

    private Instant ahora() {
        return reloj.instant().truncatedTo(ChronoUnit.SECONDS);
    }
}
