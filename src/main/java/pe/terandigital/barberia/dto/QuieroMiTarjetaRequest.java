package pe.terandigital.barberia.dto;

/** Alta de tarjeta desde "Quiero mi tarjeta": nombre, celular y consentimiento obligatorio. */
public record QuieroMiTarjetaRequest(
        String nombre,
        String telefono,
        Boolean aceptaDatos) {
}
