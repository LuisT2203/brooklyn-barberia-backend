package pe.terandigital.barberia.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.terandigital.barberia.model.RolUsuario;
import pe.terandigital.barberia.model.Usuario;
import pe.terandigital.barberia.repository.UsuarioRepository;

import pe.terandigital.barberia.exception.NoAutenticadoException;
import pe.terandigital.barberia.security.UsuarioPrincipal;
/**
 * Revalida contra la base de datos al usuario de la sesión en cada petición protegida:
 * si fue desactivado, eliminado o su barbero quedó inactivo, responde 401.
 */
@Service
public class UsuarioActualService {

    private final UsuarioRepository usuarioRepository;

    public UsuarioActualService(UsuarioRepository usuarioRepository) {
        this.usuarioRepository = usuarioRepository;
    }

    /**
     * Devuelve el usuario autenticado con negocio y barbero cargados. Lanza
     * {@link NoAutenticadoException} (401) si la sesión ya no es válida.
     */
    @Transactional(readOnly = true)
    public Usuario cargarActivo(UsuarioPrincipal principal) {
        if (principal == null) {
            throw new NoAutenticadoException();
        }
        Usuario usuario = usuarioRepository.findByIdConNegocio(principal.id())
                .orElseThrow(NoAutenticadoException::new);
        if (!usuario.puedeIniciarSesion()) {
            throw new NoAutenticadoException();
        }
        return usuario;
    }

    /** Id del negocio del usuario autenticado; siempre sale de la sesión/base, nunca del request. */
    @Transactional(readOnly = true)
    public Long negocioIdActivo(UsuarioPrincipal principal) {
        return cargarActivo(principal).getNegocio().getId();
    }

    /** Usuario autenticado obligatoriamente con rol BARBERO y barbero activo. */
    @Transactional(readOnly = true)
    public Usuario cargarBarberoActivo(UsuarioPrincipal principal) {
        Usuario usuario = cargarActivo(principal);
        if (usuario.getRol() != RolUsuario.BARBERO || usuario.getBarbero() == null) {
            throw new NoAutenticadoException();
        }
        return usuario;
    }
}
