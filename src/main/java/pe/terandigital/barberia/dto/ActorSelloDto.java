package pe.terandigital.barberia.dto;

import pe.terandigital.barberia.model.Usuario;

/**
 * Actor que otorgó un sello (dueño o barbero). {@code null} en {@code registradoPor} significa
 * sistema/migración (backfill histórico con usuario_id NULL).
 */
public record ActorSelloDto(
        Long usuarioId,
        String nombre,
        String rol,
        String correo) {

    public static ActorSelloDto desde(Usuario usuario) {
        if (usuario == null) {
            return null;
        }
        return new ActorSelloDto(
                usuario.getId(),
                usuario.getNombre(),
                usuario.getRol() == null ? null : usuario.getRol().name(),
                usuario.getCorreo());
    }
}
