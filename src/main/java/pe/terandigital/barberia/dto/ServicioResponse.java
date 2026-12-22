package pe.terandigital.barberia.dto;

import java.math.BigDecimal;
import java.util.List;

import pe.terandigital.barberia.model.Barbero;

import pe.terandigital.barberia.model.Servicio;
/** Servicio tal como lo ve el panel del dueño (incluye inactivos y vínculos con barberos). */
public record ServicioResponse(
        Long id,
        String nombre,
        String descripcion,
        BigDecimal precio,
        Integer duracionMin,
        String categoria,
        String imagenUrl,
        boolean activo,
        int orden,
        List<Long> barberosIds) {

    public static ServicioResponse desde(Servicio servicio) {
        List<Long> ids = servicio.getBarberos().stream()
                .map(Barbero::getId)
                .sorted()
                .toList();
        return new ServicioResponse(
                servicio.getId(),
                servicio.getNombre(),
                servicio.getDescripcion(),
                servicio.getPrecio(),
                servicio.getDuracionMin(),
                servicio.getCategoria(),
                servicio.getImagenUrl(),
                servicio.isActivo(),
                servicio.getOrden(),
                ids);
    }
}
