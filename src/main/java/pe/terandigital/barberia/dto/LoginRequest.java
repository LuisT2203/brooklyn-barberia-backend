package pe.terandigital.barberia.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
        @NotBlank(message = "El correo es obligatorio")
        @Email(message = "El correo no tiene un formato válido")
        @Size(max = 254, message = "El correo no puede superar los 254 caracteres")
        String correo,

        @NotBlank(message = "La contraseña es obligatoria")
        @Size(max = 200, message = "La contraseña no puede superar los 200 caracteres")
        String contrasena) {

    public LoginRequest {
        // Se recorta antes de validar para aceptar correos con espacios accidentales;
        // el servicio y la entidad además lo pasan a minúsculas.
        correo = correo == null ? null : correo.trim();
    }
}
