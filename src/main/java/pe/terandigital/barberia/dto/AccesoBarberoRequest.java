package pe.terandigital.barberia.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Cuerpo para crear o actualizar el acceso al panel de un barbero. La contraseña exige mínimo
 * 10 caracteres y se guarda con BCrypt (fuerza 12); nunca se devuelve ni se registra en logs.
 */
public record AccesoBarberoRequest(
        @NotBlank(message = "El correo es obligatorio")
        @Email(message = "El correo no tiene un formato válido")
        @Size(max = 254, message = "El correo no puede superar los 254 caracteres")
        String correo,

        @NotBlank(message = "La contraseña es obligatoria")
        @Size(min = 10, message = "La contraseña debe tener al menos 10 caracteres")
        @Size(max = 200, message = "La contraseña no puede superar los 200 caracteres")
        String contrasena) {

    public AccesoBarberoRequest {
        correo = correo == null ? null : correo.trim();
    }
}
