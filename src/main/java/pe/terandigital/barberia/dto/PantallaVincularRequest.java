package pe.terandigital.barberia.dto;

/** Body de POST /api/admin/pantalla/vincular: codigo de 6 digitos mostrado por la TV. */
public record PantallaVincularRequest(String codigo) {
}
