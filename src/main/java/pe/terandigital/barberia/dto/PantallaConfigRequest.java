package pe.terandigital.barberia.dto;

/** Body de PUT /api/admin/pantalla: URL de YouTube (vacia/null la borra), activa y nombre opcional. */
public record PantallaConfigRequest(
        String youtubeUrl,
        Boolean activa,
        String nombre) {
}
