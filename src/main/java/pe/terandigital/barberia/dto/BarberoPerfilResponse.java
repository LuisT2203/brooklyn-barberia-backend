package pe.terandigital.barberia.dto;

/** Datos del barbero autenticado (su propia ficha y su negocio); nunca datos de otros barberos. */
public record BarberoPerfilResponse(
        Long id,
        String nombre,
        String correo,
        String fotoUrl,
        boolean activo,
        NegocioResponse negocio) {
}
