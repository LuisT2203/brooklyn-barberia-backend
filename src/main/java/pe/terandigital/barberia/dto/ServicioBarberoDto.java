package pe.terandigital.barberia.dto;


import pe.terandigital.barberia.model.Servicio;
/** Servicio activo que realiza el barbero autenticado (para el selector opcional del escáner). */
public record ServicioBarberoDto(
        Long id,
        String nombre) {
}
