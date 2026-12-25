package pe.terandigital.barberia.dto;

/** Registro de un inicio de sesi�n exitoso para la tarjeta de accesos recientes del due�o. */
public record AccesoRecienteDto(
        Long id,
        String fecha,
        Long usuarioId,
        String correo,
        String rol,
        String ip) {
}
