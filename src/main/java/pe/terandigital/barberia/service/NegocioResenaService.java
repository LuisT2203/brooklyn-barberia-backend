package pe.terandigital.barberia.service;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.terandigital.barberia.security.UsuarioPrincipal;
import pe.terandigital.barberia.exception.SolicitudInvalidaException;
import pe.terandigital.barberia.model.Usuario;

import pe.terandigital.barberia.dto.ResenaRequest;
import pe.terandigital.barberia.dto.ResenaResponse;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.repository.NegocioRepository;
/**
 * Link de resena configurable del negocio (solo dueño para editar; el barbero solo lo lee).
 * Acepta cualquier URL http/https (Google Maps u otra), maximo 500 caracteres; vacio o null
 * limpia el link. Es el enlace manual que se muestra con QR al finalizar una atencion; todavia
 * no hay envio automatico por WhatsApp ni cooldown.
 */
@Service
public class NegocioResenaService {

    public static final int MAX_URL = 500;

    private final NegocioRepository negocioRepository;
    private final AuditoriaService auditoriaService;
    private final UsuarioActualService usuarioActual;

    public NegocioResenaService(
            NegocioRepository negocioRepository,
            AuditoriaService auditoriaService,
            UsuarioActualService usuarioActual) {
        this.negocioRepository = negocioRepository;
        this.auditoriaService = auditoriaService;
        this.usuarioActual = usuarioActual;
    }

    @Transactional(readOnly = true)
    public ResenaResponse obtenerAdmin(UsuarioPrincipal principal) {
        Usuario usuario = usuarioActual.cargarActivo(principal);
        return new ResenaResponse(usuario.getNegocio().getUrlResena());
    }

    @Transactional
    public ResenaResponse actualizar(UsuarioPrincipal principal, ResenaRequest solicitud) {
        Usuario usuario = usuarioActual.cargarActivo(principal);
        String url = normalizarUrl(solicitud == null ? null : solicitud.urlResena());
        Negocio negocio = usuario.getNegocio();
        negocio.setUrlResena(url);
        Negocio guardado = negocioRepository.saveAndFlush(negocio);

        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("negocioId", guardado.getId());
        datos.put("urlResena", url);
        auditoriaService.registrar(
                guardado.getId(), usuario.getId(), "negocio.configurar_resena", "negocio", guardado.getId(), datos);
        return new ResenaResponse(guardado.getUrlResena());
    }

    /** Lectura para el barbero autenticado (su negocio sale de la sesion). */
    @Transactional(readOnly = true)
    public ResenaResponse obtenerBarbero(UsuarioPrincipal principal) {
        Usuario usuario = usuarioActual.cargarBarberoActivo(principal);
        return new ResenaResponse(usuario.getNegocio().getUrlResena());
    }

    /**
     * Valida el link: null o vacio -> null (limpia); si no, URL absoluta http/https con host,
     * sin espacios y de hasta 500 caracteres. Rechaza javascript:, data:, etc.
     */
    public static String normalizarUrl(String valor) {
        if (valor == null) {
            return null;
        }
        String limpia = valor.trim();
        if (limpia.isEmpty()) {
            return null;
        }
        if (limpia.length() > MAX_URL) {
            throw new SolicitudInvalidaException(
                    "La URL de resena no puede superar " + MAX_URL + " caracteres");
        }
        URI uri;
        try {
            uri = new URI(limpia);
        } catch (URISyntaxException ex) {
            throw new SolicitudInvalidaException("La URL de resena debe ser un enlace http o https valido");
        }
        String esquema = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        String host = uri.getHost();
        if (!esHttpOhttps(esquema) || host == null || host.isBlank()) {
            throw new SolicitudInvalidaException("La URL de resena debe ser un enlace http o https valido");
        }
        return limpia;
    }

    private static boolean esHttpOhttps(String esquema) {
        return "http".equals(esquema) || "https".equals(esquema);
    }
}
