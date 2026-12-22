package pe.terandigital.barberia.dto;

/** Acceso al panel de un barbero: solo el correo, nunca el hash ni la contraseña. */
public record AccesoBarberoResponse(String correo) {
}
