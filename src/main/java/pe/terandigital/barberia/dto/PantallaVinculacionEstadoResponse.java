package pe.terandigital.barberia.dto;

/** Estado de una solicitud de vinculacion de TV consultada por la propia TV. */
public record PantallaVinculacionEstadoResponse(String estado) {

    public static final String PENDIENTE = "PENDIENTE";
    public static final String APROBADA = "APROBADA";
    public static final String EXPIRADA = "EXPIRADA";
}
