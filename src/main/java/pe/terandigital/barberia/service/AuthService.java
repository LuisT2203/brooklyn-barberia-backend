package pe.terandigital.barberia.service;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.terandigital.barberia.dto.NegocioResponse;
import pe.terandigital.barberia.model.Usuario;
import pe.terandigital.barberia.repository.UsuarioRepository;

import pe.terandigital.barberia.dto.LoginRequest;
import pe.terandigital.barberia.dto.SesionResponse;
import pe.terandigital.barberia.exception.CredencialesInvalidasException;
import pe.terandigital.barberia.exception.DemasiadosIntentosException;
import pe.terandigital.barberia.exception.NoAutenticadoException;
import pe.terandigital.barberia.model.Bloqueo;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.security.UsuarioPrincipal;
/**
 * Autenticación basada en sesión HTTP (sin JWT) para dueños y barberos.
 */
@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final UsuarioRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;
    private final IntentosLoginService intentosLogin;
    private final AuditoriaService auditoriaService;
    private final SecurityContextRepository securityContextRepository;
    private final SecurityContextHolderStrategy contextHolder = SecurityContextHolder.getContextHolderStrategy();
    private final SecurityContextLogoutHandler logoutHandler = new SecurityContextLogoutHandler();
    private final Clock reloj;

    /**
     * Hash BCrypt de relleno para gastar tiempo similar cuando el correo no existe o es ambiguo
     * y no filtrar por tiempos de respuesta si el correo está registrado.
     */
    private final String hashSenuelo;

    public AuthService(
            UsuarioRepository usuarioRepository,
            PasswordEncoder passwordEncoder,
            IntentosLoginService intentosLogin,
            AuditoriaService auditoriaService,
            SecurityContextRepository securityContextRepository,
            Clock reloj) {
        this.usuarioRepository = usuarioRepository;
        this.passwordEncoder = passwordEncoder;
        this.intentosLogin = intentosLogin;
        this.auditoriaService = auditoriaService;
        this.securityContextRepository = securityContextRepository;
        this.reloj = reloj;
        this.hashSenuelo = passwordEncoder.encode("senuelo-" + UUID.randomUUID());
    }

    @Transactional
    public SesionResponse iniciarSesion(
            LoginRequest solicitud,
            String ip,
            HttpServletRequest request,
            HttpServletResponse response) {

        String correo = Usuario.normalizarCorreo(solicitud.correo());
        String clave = IntentosLoginService.clave(correo, ip);

        long restantes = intentosLogin.segundosBloqueoRestantes(clave);
        if (restantes > 0) {
            log.warn("Inicio de sesión rechazado por bloqueo temporal desde IP {}", ip);
            throw new DemasiadosIntentosException(restantes);
        }

        Usuario usuario = autenticar(correo, solicitud.contrasena());
        if (usuario == null) {
            long bloqueo = intentosLogin.registrarFallo(clave);
            if (bloqueo > 0) {
                log.warn("Bloqueo temporal activado por demasiados intentos fallidos desde IP {}", ip);
                throw new DemasiadosIntentosException(bloqueo);
            }
            log.warn("Intento de inicio de sesión fallido desde IP {}", ip);
            throw new CredencialesInvalidasException();
        }

        intentosLogin.registrarExito(clave);

        usuario.setUltimoAccesoEn(reloj.instant());
        usuarioRepository.save(usuario);
        registrarAcceso(usuario, ip, request);

        UsuarioPrincipal principal = UsuarioPrincipal.desde(usuario);
        UsernamePasswordAuthenticationToken autenticacion = UsernamePasswordAuthenticationToken.authenticated(
                principal, null, principal.getAuthorities());

        // Protección contra fijación de sesión: si ya existía una sesión, se rota su id.
        HttpSession sesionPrevia = request.getSession(false);
        if (sesionPrevia != null) {
            request.changeSessionId();
        }

        SecurityContext contexto = contextHolder.createEmptyContext();
        contexto.setAuthentication(autenticacion);
        contextHolder.setContext(contexto);
        securityContextRepository.saveContext(contexto, request, response);

        log.info("Inicio de sesión exitoso de usuario id={} rol={} del negocio id={}",
                usuario.getId(), usuario.getRol(), usuario.getNegocio().getId());
        return SesionResponse.desde(usuario);
    }

    /**
     * Devuelve el usuario si el correo corresponde a exactamente un usuario habilitado y la
     * contraseña coincide. Si hay 0 o más de un usuario con ese correo (duplicado entre negocios),
     * falla cerrado. Un usuario BARBERO solo entra si su barbero existe y está activo.
     */
    /**
     * Registra el inicio de sesión en auditoría (sin contraseñas ni hashes) para la lista de
     * accesos recientes del dueño. Se ejecuta dentro de la transacción del login.
     */
    private void registrarAcceso(Usuario usuario, String ip, HttpServletRequest request) {
        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("correo", usuario.getCorreo());
        datos.put("rol", usuario.getRol().name());
        if (ip != null && !ip.isBlank()) {
            datos.put("ip", ip);
        }
        String navegador = request.getHeader("User-Agent");
        if (navegador != null && !navegador.isBlank()) {
            datos.put("navegador", navegador.length() > 180 ? navegador.substring(0, 180) : navegador);
        }
        auditoriaService.registrar(
                usuario.getNegocio().getId(),
                usuario.getId(),
                AccesoPanelService.ACCION_LOGIN,
                "usuario",
                usuario.getId(),
                datos);
    }

    private Usuario autenticar(String correo, String contrasena) {
        List<Usuario> candidatos = usuarioRepository.findByCorreoConNegocio(correo);
        if (candidatos.size() != 1) {
            if (candidatos.size() > 1) {
                log.warn("Inicio de sesión rechazado: el correo coincide con más de un usuario (se falla cerrado)");
            }
            passwordEncoder.matches(contrasena, hashSenuelo);
            return null;
        }
        Usuario candidato = candidatos.get(0);
        boolean coincide = passwordEncoder.matches(contrasena, candidato.getContrasenaHash());
        if (!coincide || !candidato.puedeIniciarSesion()) {
            return null;
        }
        return candidato;
    }

    @Transactional(readOnly = true)
    public SesionResponse obtenerSesion(UsuarioPrincipal principal) {
        if (principal == null) {
            throw new NoAutenticadoException();
        }
        Usuario usuario = usuarioRepository.findByIdConNegocio(principal.id())
                .filter(Usuario::puedeIniciarSesion)
                .orElseThrow(NoAutenticadoException::new);
        return SesionResponse.desde(usuario);
    }

    /**
     * Negocio del usuario autenticado. El id del usuario y su negocio salen del principal
     * guardado en la sesión; nunca de parámetros del request. Si el usuario fue desactivado o
     * eliminado, responde 401.
     */
    @Transactional(readOnly = true)
    public NegocioResponse obtenerNegocio(UsuarioPrincipal principal) {
        if (principal == null) {
            throw new NoAutenticadoException();
        }
        Usuario usuario = usuarioRepository.findByIdConNegocio(principal.id())
                .filter(Usuario::puedeIniciarSesion)
                .orElseThrow(NoAutenticadoException::new);
        return NegocioResponse.desde(usuario.getNegocio());
    }

    public void cerrarSesion(HttpServletRequest request, HttpServletResponse response, Authentication autenticacion) {
        logoutHandler.logout(request, response, autenticacion);
    }
}
