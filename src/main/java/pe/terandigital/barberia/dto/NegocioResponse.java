package pe.terandigital.barberia.dto;


import pe.terandigital.barberia.model.Negocio;
public record NegocioResponse(
        Long id,
        String slug,
        String nombre,
        String direccion,
        String telefono,
        String emailContacto,
        String instagramUrl,
        String logoUrl,
        String colorMarca,
        String zonaHoraria,
        String moneda,
        String urlResena) {

    public static NegocioResponse desde(Negocio negocio) {
        return new NegocioResponse(
                negocio.getId(),
                negocio.getSlug(),
                negocio.getNombre(),
                negocio.getDireccion(),
                negocio.getTelefono(),
                negocio.getEmailContacto(),
                negocio.getInstagramUrl(),
                negocio.getLogoUrl(),
                negocio.getColorMarca(),
                negocio.getZonaHoraria(),
                negocio.getMoneda(),
                negocio.getUrlResena());
    }
}
