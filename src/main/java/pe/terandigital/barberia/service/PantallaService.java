package pe.terandigital.barberia.service;

import java.time.Clock;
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
import pe.terandigital.barberia.model.Pantalla;
import pe.terandigital.barberia.repository.PantallaRepository;
import pe.terandigital.barberia.util.TokenPantalla;
import pe.terandigital.barberia.util.YouTubeUrl;
/**
 * Pantalla TV simple (demo) y enlace público por token:
 * <ul>
 *   <li>Dueño: obtiene la configuración (crea la fila por defecto si falta), guarda nombre,
 *       {@code activa} y URL de YouTube validada/canonicalizada, y genera/rota el enlace de TV.
 *       El token aleatorio (43 chars) se devuelve una sola vez y solo se persiste su SHA-256.</li>
 *   <li>TV: {@code GET /api/publico/tv/{token}} resuelve el hash a una pantalla activa, consume
 *       el bucket de consultas por IP y devuelve la agenda de hoy (solo CONFIRMADA y EN_ATENCION,
 *       nombre corto del cliente, sin teléfonos ni IDs de cliente) con barberos activos y el
 *       YouTube normalizado. Token inválido o pantalla inactiva → 404 genérico.</li>
 * </ul>
 */
@Service
public class PantallaService {

    public static final String MENSAJE_ENLACE_INVALIDO = "Enlace de pantalla no válido";
    public static final int MAX_NOMBRE = 80;
    private static final int MAX_INTENTOS_TOKEN = 5;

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
        pantalla.setYoutubeUrl(video == null ? null : video.urlCanonica());
        pantalla.setActualizadoEn(ahora);
        Pantalla guardada = pantallaRepository.saveAndFlush(pantalla);

        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("pantallaId", guardada.getId());
        datos.put("nombre", guardada.getNombre());
        datos.put("activa", guardada.isActiva());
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
        pantalla.setActualizadoEn(ahora());
        Pantalla guardada = pantallaRepository.saveAndFlush(pantalla);

        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("pantallaId", guardada.getId());
        datos.put("enlaceRotado", true);
        auditoriaService.registrar(
                negocioId, usuario.getId(), "pantalla.rotar_enlace", "pantalla", guardada.getId(), datos);

        return new PantallaEnlaceResponse("/tv/" + token);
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
        return new PantallaPublicaResponse(negocioDto, hoy.toString(), barberos, citas, youtube);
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
                        (negocio_id, nombre, token_hash, youtube_url, activa, creado_en, actualizado_en)
                    VALUES (?, ?, NULL, NULL, TRUE, ?, ?)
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
