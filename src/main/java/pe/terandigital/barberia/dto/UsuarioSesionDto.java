package pe.terandigital.barberia.dto;

import pe.terandigital.barberia.model.Usuario;

import pe.terandigital.barberia.security.UsuarioPrincipal;
/**
 * Datos públicos del usuario autenticado (nunca el hash). Incluye el rol efectivo y, para
 * barberos, el id y nombre del barbero vinculado.
 */
public record UsuarioSesionDto(
        Long id,
        String correo,
        String nombre,
        String rol,
        Long barberoId,
        String barberoNombre) {

    public static UsuarioSesionDto desde(Usuario usuario) {
        return new UsuarioSesionDto(
                usuario.getId(),
                usuario.getCorreo(),
                usuario.getNombre(),
                usuario.getRol().name(),
                usuario.getBarbero() == null ? null : usuario.getBarbero().getId(),
                usuario.getBarbero() == null ? null : usuario.getBarbero().getNombre());
    }

    public static UsuarioSesionDto desde(UsuarioPrincipal principal) {
        return new UsuarioSesionDto(
                principal.id(),
                principal.correo(),
                principal.nombre(),
                principal.rol().name(),
                principal.barberoId(),
                principal.barberoNombre());
    }
}
