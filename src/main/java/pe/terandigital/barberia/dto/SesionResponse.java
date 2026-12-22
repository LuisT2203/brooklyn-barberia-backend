package pe.terandigital.barberia.dto;

import pe.terandigital.barberia.model.Usuario;

/**
 * Sesión del equipo (dueño o barbero): datos públicos del usuario (nunca el hash) y resumen
 * del negocio.
 */
public record SesionResponse(UsuarioSesionDto usuario, NegocioResumenDto negocio) {

    public static SesionResponse desde(Usuario usuario) {
        return new SesionResponse(
                UsuarioSesionDto.desde(usuario),
                NegocioResumenDto.desde(usuario.getNegocio()));
    }
}
