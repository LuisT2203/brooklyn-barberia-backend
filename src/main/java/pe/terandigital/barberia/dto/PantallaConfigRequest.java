package pe.terandigital.barberia.dto;

/** Body de PUT /api/admin/pantalla: URL de YouTube (vacía/null la borra), activa, modo ligero y nombre opcionales. */
public record PantallaConfigRequest(
        String youtubeUrl,
        Boolean activa,
        String nombre,
        Boolean modoLigero) {
}
