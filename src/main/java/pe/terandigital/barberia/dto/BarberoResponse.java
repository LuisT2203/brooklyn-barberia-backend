package pe.terandigital.barberia.dto;

import java.util.List;

import pe.terandigital.barberia.model.Barbero;
/** Barbero tal como lo ve el panel del dueño, con sus servicios y su acceso (si existe). */
public record BarberoResponse(
        Long id,
        String nombre,
        String fotoUrl,
        boolean activo,
        int orden,
        List<Long> serviciosIds,
        AccesoBarberoResponse acceso) {
}
