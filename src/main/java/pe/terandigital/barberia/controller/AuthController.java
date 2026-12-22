package pe.terandigital.barberia.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pe.terandigital.barberia.dto.CsrfResponse;
import pe.terandigital.barberia.dto.LoginRequest;
import pe.terandigital.barberia.dto.SesionResponse;
import pe.terandigital.barberia.security.UsuarioPrincipal;
import pe.terandigital.barberia.service.AuthService;
/**
 * Autenticación del equipo (dueño y barberos). Las rutas se mantienen bajo /api/admin/auth
 * por compatibilidad; el resto de /api/admin/** es exclusivo del dueño.
 */
@RestController
@RequestMapping("/api/admin/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    /**
     * Público. Materializa la cookie XSRF-TOKEN (no HttpOnly) y devuelve el token y el header
     * que el frontend debe enviar en cada petición mutante.
     */
    @GetMapping("/csrf")
    public CsrfResponse csrf(CsrfToken csrfToken) {
        return new CsrfResponse(csrfToken.getToken(), csrfToken.getHeaderName());
    }

    @PostMapping("/login")
    public SesionResponse login(
            @Valid @RequestBody LoginRequest solicitud,
            HttpServletRequest request,
            HttpServletResponse response) {
        return authService.iniciarSesion(solicitud, request.getRemoteAddr(), request, response);
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            HttpServletRequest request,
            HttpServletResponse response,
            Authentication authentication) {
        authService.cerrarSesion(request, response, authentication);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public SesionResponse me(@AuthenticationPrincipal UsuarioPrincipal principal) {
        return authService.obtenerSesion(principal);
    }
}
