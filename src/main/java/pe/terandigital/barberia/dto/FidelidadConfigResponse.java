package pe.terandigital.barberia.dto;


import pe.terandigital.barberia.model.TarjetaFidelidad;
/** Configuración vigente de la tarjeta de fidelidad del negocio. */
public record FidelidadConfigResponse(
        String nombre,
        int sellosRequeridos,
        String premio,
        boolean activa) {

    public static FidelidadConfigResponse desde(TarjetaFidelidad config) {
        return new FidelidadConfigResponse(
                config.getNombre(),
                config.getSellosRequeridos(),
                config.getPremio(),
                config.isActiva());
    }

    public static FidelidadConfigResponse porDefecto() {
        return new FidelidadConfigResponse(
                TarjetaFidelidad.NOMBRE_POR_DEFECTO,
                TarjetaFidelidad.SELLOS_POR_DEFECTO,
                TarjetaFidelidad.PREMIO_POR_DEFECTO,
                true);
    }
}
