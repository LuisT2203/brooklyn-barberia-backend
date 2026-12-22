package pe.terandigital.barberia.dto;


import pe.terandigital.barberia.model.Negocio;
public record NegocioResumenDto(Long id, String slug, String nombre) {

    public static NegocioResumenDto desde(Negocio negocio) {
        return new NegocioResumenDto(negocio.getId(), negocio.getSlug(), negocio.getNombre());
    }
}
