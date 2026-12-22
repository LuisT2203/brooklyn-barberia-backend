package pe.terandigital.barberia.security;

import java.util.Collection;
import java.util.List;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import pe.terandigital.barberia.model.RolUsuario;
import pe.terandigital.barberia.model.Usuario;

/**
 * Principal que se guarda en la sesión HTTP. No contiene el hash de la contraseña.
 * El negocio y el barbero (si aplica) se toman siempre de aquí o de la base de datos,
 * nunca de parámetros del request.
 */
public record UsuarioPrincipal(
        Long id,
        Long negocioId,
        String correo,
        String nombre,
        RolUsuario rol,
        Long barberoId,
        String barberoNombre) implements UserDetails {

    private static final long serialVersionUID = 1L;

    public static UsuarioPrincipal desde(Usuario usuario) {
        Long idBarbero = usuario.getBarbero() == null ? null : usuario.getBarbero().getId();
        String nombreBarbero = usuario.getBarbero() == null ? null : usuario.getBarbero().getNombre();
        return new UsuarioPrincipal(
                usuario.getId(),
                usuario.getNegocio().getId(),
                usuario.getCorreo(),
                usuario.getNombre(),
                usuario.getRol(),
                idBarbero,
                nombreBarbero);
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + rol.name()));
    }

    @Override
    public String getPassword() {
        return null;
    }

    @Override
    public String getUsername() {
        return correo;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return true;
    }
}
