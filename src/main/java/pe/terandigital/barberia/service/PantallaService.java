package pe.terandigital.barberia.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.terandigital.barberia.util.TiempoNegocio;
import pe.terandigital.barberia.security.UsuarioPrincipal;
import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.repository.BarberoRepository;
import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.repository.CitaRepository;
import pe.terandigital.barberia.model.EstadoCita;
import pe.terandigital.barberia.exception.RecursoNoEncontradoException;
import pe.terandigital.barberia.exception.SolicitudInvalidaException;
import pe.terandigital.barberia.util.NombreCorto;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.repository.NegocioRepository;
import pe.terandigital.barberia.config.LimitesPublicos;
import pe.terandigital.barberia.model.Usuario;

import pe.terandigital.barberia.dto.CitaDto;
import pe.terandigital.barberia.dto.PantallaConfigRequest;
import pe.terandigital.barberia.dto.PantallaConfigResponse;
import pe.terandigital.barberia.dto.PantallaEnlaceResponse;
import pe.terandigital.barberia.dto.PantallaPublicaResponse;
import pe.terandigital.barberia.dto.PantallaVinculacionEstadoResponse;
import pe.terandigital.barberia.dto.PantallaVinculacionResponse;
import pe.terandigital.barberia.dto.PantallaVincularRequest;
import pe.terandigital.barberia.model.Pantalla;
import pe.terandigital.barberia.repository.PantallaRepository;
import pe.terandigital.barberia.util.TokenPantalla;
import pe.terandigital.barberia.util.YouTubeUrl;
/**
 * Pantalla TV simple (demo) y enlace público por token:
 * <ul>
 *   <li>Dueño: obtiene la configuración (crea la fila por defecto si falta), guarda nombre,
 *       {@code activa}, {@code modoLigero} y URL de YouTube validada/canonicalizada, y genera/rota el enlace de TV.
 *       El token aleatorio (43 chars) se devuelve una sola vez y solo se persiste su SHA-256.</li>
 *   <li>TV: {@code GET /api/publico/tv/{token}} resuelve el hash a una pantalla activa, consume
 *       el bucket de consultas por IP y devuelve la agenda de hoy (solo CONFIRMADA y EN_ATENCION,
 *       nombre corto del cliente, sin teléfonos ni IDs de cliente) con barberos activos, el
 *       YouTube normalizado y {@code modoLigero}. Token inválido o pantalla inactiva → 404 genérico.</li>
 * </ul>
 */
@Service
public class PantallaService {

    public static final String MENSAJE_ENLACE_INVALIDO = "Enlace de pantalla no válido";
    public static final String MENSAJE_VINCULACION_NO_ENCONTRADA = "Vinculación no encontrada";
    public static final int MAX_NOMBRE = 80;
    private static final int MAX_INTENTOS_TOKEN = 5;
    private static final int MAX_INTENTOS_CODIGO = 25;
    private static final Duration DURACION_VINCULACION = Duration.ofMinutes(10);
    private static final SecureRandom CODIGO_RANDOM = new SecureRandom();

    private static final DateTimeFormatter FORMATO_HORA = DateTimeFormatter.ofPattern("HH:mm");
    private static final Set<EstadoCita> ESTADOS_TV =
            Set.of(EstadoCita.CONFIRMADA, EstadoCita.EN_ATENCION);

    private final PantallaRepository pantallaRepository;
    private final NegocioRepository negocioRepository;
    private final BarberoRepository barberoRepository;
    private final CitaRepository citaRepository;
    private final JdbcTemplate jdbcTemplate;
    private final AuditoriaService auditoriaService;
    private final UsuarioActualService usuarioActual;
    private final LimitesPublicos limites;
    private final Clock reloj;

    public PantallaService(
            PantallaRepository pantallaRepository,
            NegocioRepository negocioRepository,
            BarberoRepository barberoRepository,
            CitaRepository citaRepository,
            JdbcTemplate jdbcTemplate,
            AuditoriaService auditoriaService,
            UsuarioActualService usuarioActual,
            LimitesPublicos limites,
            Clock reloj) {
        this.pantallaRepository = pantallaRepository;
        this.negocioRepository = negocioRepository;
        this.barberoRepository = barberoRepository;
        this.citaRepository = citaRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.auditoriaService = auditoriaService;
        this.usuarioActual = usuarioActual;
        this.limites = limites;
        this.reloj = reloj;
    }

    // ------------------------------------------------------------------ Dueño

    @Transactional
    public PantallaConfigResponse obtenerAdmin(UsuarioPrincipal principal) {
        Usuario usuario = usuarioActual.cargarActivo(principal);
        Pantalla pantalla = obtenerOCrear(usuario.getNegocio().getId());
        return PantallaConfigResponse.desde(pantalla);
    }

    @Transactional
    public PantallaConfigResponse actualizarConfig(UsuarioPrincipal principal, PantallaConfigRequest solicitud) {
        Usuario usuario = usuarioActual.cargarActivo(principal);
        if (solicitud == null) {
            throw new SolicitudInvalidaException("Solicitud inválida");
        }
        if (solicitud.activa() == null) {
            throw new SolicitudInvalidaException("Indica si la pantalla está activa");
        }
        String nombreSolicitado = null;
        if (solicitud.nombre() != null) {
            nombreSolicitado = solicitud.nombre().trim().replaceAll("\\s+", " ");
            if (nombreSolicitado.isEmpty()) {
                throw new SolicitudInvalidaException("El nombre de la pantalla es obligatorio");
            }
            if (nombreSolicitado.length() > MAX_NOMBRE) {
                throw new SolicitudInvalidaException(
                        "El nombre de la pantalla no puede superar " + MAX_NOMBRE + " caracteres");
            }
        }
        YouTubeUrl.Resultado video = null;
        if (solicitud.youtubeUrl() != null && !solicitud.youtubeUrl().trim().isEmpty()) {
            video = YouTubeUrl.parsear(solicitud.youtubeUrl());
        }

        Long negocioId = usuario.getNegocio().getId();
        Pantalla pantalla = obtenerOCrear(negocioId);
        Instant ahora = ahora();
        if (nombreSolicitado != null) {
            pantalla.setNombre(nombreSolicitado);
        }
        pantalla.setActiva(solicitud.activa());
        if (solicitud.modoLigero() != null) {
            pantalla.setModoLigero(solicitud.modoLigero());
        }
        pantalla.setYoutubeUrl(video == null ? null : video.urlCanonica());
        pantalla.setActualizadoEn(ahora);
        Pantalla guardada = pantallaRepository.saveAndFlush(pantalla);

        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("pantallaId", guardada.getId());
        datos.put("nombre", guardada.getNombre());
        datos.put("activa", guardada.isActiva());
        datos.put("modoLigero", guardada.isModoLigero());
        datos.put("youtubeUrl", guardada.getYoutubeUrl());
        datos.put("youtubeTipo", video == null ? null : video.tipo());
        datos.put("youtubeId", video == null ? null : video.id());
        auditoriaService.registrar(
                negocioId, usuario.getId(), "pantalla.configurar", "pantalla", guardada.getId(), datos);

        return PantallaConfigResponse.desde(guardada);
    }

    /**
     * Genera un token nuevo (o rota el existente): guarda solo su SHA-256, reemplaza el hash
     * anterior (el enlace viejo deja de servir) y devuelve {@code /tv/{token}} una única vez.
     */
    @Transactional
    public PantallaEnlaceResponse rotarEnlace(UsuarioPrincipal principal) {
        Usuario usuario = usuarioActual.cargarActivo(principal);
        Long negocioId = usuario.getNegocio().getId();
        Pantalla pantalla = obtenerOCrear(negocioId);

        String token = null;
        String hash = null;
        for (int intento = 0; intento < MAX_INTENTOS_TOKEN; intento++) {
            String candidato = TokenPantalla.generar();
            String candidatoHash = TokenPantalla.hash(candidato);
            var existente = pantallaRepository.findByTokenHashConNegocio(candidatoHash);
            if (existente.isEmpty()
                    || existente.get().getId().equals(pantalla.getId())) {
                token = candidato;
                hash = candidatoHash;
                break;
            }
        }
        if (token == null || hash == null) {
            throw new IllegalStateException("No se pudo generar un token único para la pantalla");
        }

        pantalla.setTokenHash(hash);
        limpiarVinculacion(pantalla);
        pantalla.setActualizadoEn(ahora());
        Pantalla guardada = pantallaRepository.saveAndFlush(pantalla);

        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("pantallaId", guardada.getId());
        datos.put("enlaceRotado", true);
        auditoriaService.registrar(
                negocioId, usuario.getId(), "pantalla.rotar_enlace", "pantalla", guardada.getId(), datos);

        return new PantallaEnlaceResponse("/tv/" + token);
    }

    // ------------------------------------------------------------------ Vinculacion por codigo

    /**
     * Aprueba con el codigo de 6 digitos mostrado por la TV. El token de la solicitud pasa a ser
     * el token del enlace (reemplaza al anterior); la TV lo recoge por su polling de estado y lo
     * empieza a usar. Codigo vencido, inexistente o ya usado: 400.
     */
    @Transactional
    public PantallaConfigResponse vincularTv(UsuarioPrincipal principal, PantallaVincularRequest solicitud) {
        Usuario usuario = usuarioActual.cargarActivo(principal);
        if (solicitud == null || solicitud.codigo() == null || solicitud.codigo().isBlank()) {
            throw new SolicitudInvalidaException("El código de vinculación es obligatorio");
        }
        String codigo = solicitud.codigo().trim().replaceAll("[\\s-]+", "");
        if (!codigo.matches("\\d{6}")) {
            throw new SolicitudInvalidaException("El código de vinculación debe tener 6 dígitos");
        }
        Long negocioId = usuario.getNegocio().getId();
        Pantalla pantalla = obtenerOCrear(negocioId);
        Instant ahora = ahora();
        if (pantalla.getVinculacionSolicitudHash() == null || pantalla.getVinculacionCodigoHash() == null) {
            throw new SolicitudInvalidaException(
                    "No hay una TV esperando vinculación. Pídele que genere un código nuevo.");
        }
        if (pantalla.getVinculacionAprobadaEn() != null) {
            throw new SolicitudInvalidaException(
                    "La vinculación ya fue aprobada. Si quieres vincular otra TV, pídele un código nuevo.");
        }
        if (pantalla.getVinculacionExpiraEn() == null || !pantalla.getVinculacionExpiraEn().isAfter(ahora)) {
            throw new SolicitudInvalidaException(
                    "El código de vinculación venció. Pídele a la TV que genere uno nuevo.");
        }
        String ingresadoHash = TokenPantalla.hash(codigo);
        if (!MessageDigest.isEqual(
                ingresadoHash.getBytes(StandardCharsets.US_ASCII),
                pantalla.getVinculacionCodigoHash().getBytes(StandardCharsets.US_ASCII))) {
            throw new SolicitudInvalidaException("El código de vinculación es incorrecto");
        }

        String nuevoTokenHash = pantalla.getVinculacionSolicitudHash();
        pantalla.setTokenHash(nuevoTokenHash);
        pantalla.setVinculacionCodigoHash(null);
        pantalla.setVinculacionExpiraEn(null);
        pantalla.setVinculacionAprobadaEn(ahora);
        pantalla.setActualizadoEn(ahora);
        Pantalla guardada = pantallaRepository.saveAndFlush(pantalla);

        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("pantallaId", guardada.getId());
        datos.put("vinculada", true);
        auditoriaService.registrar(
                negocioId, usuario.getId(), "pantalla.vincular", "pantalla", guardada.getId(), datos);

        return PantallaConfigResponse.desde(guardada);
    }

    /**
     * La TV sin enlace pide un codigo de vinculacion. En la instalacion hay un solo negocio
     * (igual que el resto de la app): se asocia a su pantalla (se crea por defecto si falta).
     * Devuelve el codigo de 6 digitos, el token de la solicitud y su vencimiento.
     */
    @Transactional
    public PantallaVinculacionResponse crearVinculacionTv(String ip) {
        limites.exigirEscritura(ip);
        Negocio negocio = negocioRepository.findFirstByOrderByIdAsc()
                .orElseThrow(() -> new RecursoNoEncontradoException("Negocio no encontrado"));
        Pantalla pantalla = obtenerOCrear(negocio.getId());
        Instant ahora = ahora();
        String solicitudToken = TokenPantalla.generar();
        String codigo = generarCodigoUnico();

        pantalla.setVinculacionSolicitudHash(TokenPantalla.hash(solicitudToken));
        pantalla.setVinculacionCodigoHash(TokenPantalla.hash(codigo));
        pantalla.setVinculacionExpiraEn(ahora.plus(DURACION_VINCULACION));
        pantalla.setVinculacionAprobadaEn(null);
        pantalla.setActualizadoEn(ahora);
        pantallaRepository.saveAndFlush(pantalla);

        return new PantallaVinculacionResponse(codigo, solicitudToken, pantalla.getVinculacionExpiraEn());
    }

    /** La TV consulta el estado de su solicitud: PENDIENTE, APROBADA o EXPIRADA. */
    @Transactional(readOnly = true)
    public PantallaVinculacionEstadoResponse consultarVinculacionTv(String solicitudToken, String ip) {
        limites.exigirConsulta(ip);
        if (solicitudToken == null || solicitudToken.isBlank()) {
            throw new RecursoNoEncontradoException(MENSAJE_VINCULACION_NO_ENCONTRADA);
        }
        Pantalla pantalla = pantallaRepository
                .findByVinculacionSolicitudHash(TokenPantalla.hash(solicitudToken))
                .orElseThrow(() -> new RecursoNoEncontradoException(MENSAJE_VINCULACION_NO_ENCONTRADA));
        if (pantalla.getVinculacionAprobadaEn() != null) {
            return new PantallaVinculacionEstadoResponse(PantallaVinculacionEstadoResponse.APROBADA);
        }
        if (pantalla.getVinculacionExpiraEn() == null
                || !pantalla.getVinculacionExpiraEn().isAfter(ahora())) {
            return new PantallaVinculacionEstadoResponse(PantallaVinculacionEstadoResponse.EXPIRADA);
        }
        return new PantallaVinculacionEstadoResponse(PantallaVinculacionEstadoResponse.PENDIENTE);
    }

    private String generarCodigoUnico() {
        for (int intento = 0; intento < MAX_INTENTOS_CODIGO; intento++) {
            String codigo = String.format(Locale.ROOT, "%06d", CODIGO_RANDOM.nextInt(1_000_000));
            if (!pantallaRepository.existsByVinculacionCodigoHash(TokenPantalla.hash(codigo))) {
                return codigo;
            }
        }
        throw new IllegalStateException("No se pudo generar un código de vinculación único");
    }

    private static void limpiarVinculacion(Pantalla pantalla) {
        pantalla.setVinculacionSolicitudHash(null);
        pantalla.setVinculacionCodigoHash(null);
        pantalla.setVinculacionExpiraEn(null);
        pantalla.setVinculacionAprobadaEn(null);
    }

    // ------------------------------------------------------------------ Público

    @Transactional(readOnly = true)
    public PantallaPublicaResponse obtenerPublica(String token, String ip) {
        limites.exigirConsulta(ip);
        if (token == null || token.isBlank()) {
            throw enlaceInvalido();
        }
        String hash = TokenPantalla.hash(token);
        Pantalla pantalla = pantallaRepository.findByTokenHashConNegocio(hash)
                .filter(Pantalla::isActiva)
                .orElseThrow(PantallaService::enlaceInvalido);

        Negocio negocio = pantalla.getNegocio();
        Long negocioId = negocio.getId();
        ZoneId zona = TiempoNegocio.zona(negocio.getZonaHoraria());
        Instant ahora = ahora();
        LocalDate hoy = TiempoNegocio.aLocal(ahora, zona).toLocalDate();
        Instant desde = TiempoNegocio.aUtc(hoy.atStartOfDay(), zona);
        Instant hasta = TiempoNegocio.aUtc(hoy.plusDays(1).atStartOfDay(), zona);

        List<PantallaPublicaResponse.BarberoDto> barberos = barberoRepository
                .findByNegocioIdAndActivoTrueOrderByOrdenAscNombreAscIdAsc(negocioId).stream()
                .map(b -> new PantallaPublicaResponse.BarberoDto(b.getId(), b.getNombre()))
                .toList();

        List<PantallaPublicaResponse.CitaDto> citas = citaRepository.delDia(negocioId, desde, hasta).stream()
                .filter(c -> ESTADOS_TV.contains(c.getEstado()))
                .sorted(Comparator.comparing(Cita::getInicio)
                        .thenComparing(c -> c.getBarbero().getNombre())
                        .thenComparing(Cita::getId))
                .map(c -> aDtoTv(c, zona))
                .toList();

        YouTubeUrl.Resultado video = pantalla.getYoutubeUrl() == null
                ? null
                : YouTubeUrl.parsear(pantalla.getYoutubeUrl());
        PantallaPublicaResponse.YouTubeDto youtube = video == null
                ? null
                : new PantallaPublicaResponse.YouTubeDto(video.tipo(), video.id());

        PantallaPublicaResponse.NegocioDto negocioDto = new PantallaPublicaResponse.NegocioDto(
                negocio.getSlug(),
                negocio.getNombre(),
                negocio.getLogoUrl(),
                negocio.getColorMarca());
        return new PantallaPublicaResponse(
                negocioDto, hoy.toString(), barberos, citas, youtube, pantalla.isModoLigero());
    }

    // ------------------------------------------------------------------ Internos

    private Pantalla obtenerOCrear(Long negocioId) {
        return pantallaRepository.findByNegocioId(negocioId).orElseGet(() -> {
            Instant ahora = ahora();
            LocalDateTime ahoraUtc = LocalDateTime.ofInstant(ahora, ZoneOffset.UTC);
            // INSERT IGNORE + relectura: seguro ante dos peticiones concurrentes del dueño.
            jdbcTemplate.update(
                    """
                    INSERT IGNORE INTO pantalla
                        (negocio_id, nombre, token_hash, youtube_url, activa, modo_ligero, creado_en, actualizado_en)
                    VALUES (?, ?, NULL, NULL, TRUE, FALSE, ?, ?)
                    """,
                    negocioId, Pantalla.NOMBRE_POR_DEFECTO, ahoraUtc, ahoraUtc);
            return pantallaRepository.findByNegocioId(negocioId)
                    .orElseThrow(() -> new IllegalStateException(
                            "No se pudo crear la pantalla del negocio " + negocioId));
        });
    }

    private static PantallaPublicaResponse.CitaDto aDtoTv(Cita cita, ZoneId zona) {
        LocalDateTime inicio = TiempoNegocio.aLocal(cita.getInicio(), zona);
        LocalDateTime fin = TiempoNegocio.aLocal(cita.getFin(), zona);
        return new PantallaPublicaResponse.CitaDto(
                FORMATO_HORA.format(inicio),
                FORMATO_HORA.format(fin),
                cita.getServicioNombre(),
                NombreCorto.abreviar(cita.getCliente().getNombre()),
                cita.getBarbero().getId(),
                cita.getBarbero().getNombre(),
                cita.getEstado().name());
    }

    private static RecursoNoEncontradoException enlaceInvalido() {
        return new RecursoNoEncontradoException(MENSAJE_ENLACE_INVALIDO);
    }

    private Instant ahora() {
        return reloj.instant().truncatedTo(ChronoUnit.SECONDS);
    }
}
