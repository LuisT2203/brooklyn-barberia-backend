package pe.terandigital.barberia.dto;

/** Body de PUT /api/admin/negocio/resena; null o vacio limpia el link. */
public record ResenaRequest(String urlResena) {
}
