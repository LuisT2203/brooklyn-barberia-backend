package pe.terandigital.barberia.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pe.terandigital.barberia.service.AuthService;
import pe.terandigital.barberia.security.UsuarioPrincipal;

import pe.terandigital.barberia.dto.NegocioResponse;
import pe.terandigital.barberia.dto.ResenaRequest;
import pe.terandigital.barberia.dto.ResenaResponse;
import pe.terandigital.barberia.service.NegocioResenaService;
@RestController
@RequestMapping("/api/admin/negocio")
public class NegocioController {

    private final AuthService authService;
    private final NegocioResenaService negocioResenaService;

    public NegocioController(AuthService authService, NegocioResenaService negocioResenaService) {
        this.authService = authService;
        this.negocioResenaService = negocioResenaService;
    }

    /**
     * Devuelve el negocio del administrador autenticado. El negocio sale exclusivamente de la
     * sesión (usuario autenticado); se ignora cualquier parámetro o cuerpo que intente indicar otro.
     */
    @GetMapping
    public NegocioResponse obtener(@AuthenticationPrincipal UsuarioPrincipal principal) {
        return authService.obtenerNegocio(principal);
    }

    /** Link de resena configurable del negocio (solo dueño). */
    @GetMapping("/resena")
    public ResenaResponse obtenerResena(@AuthenticationPrincipal UsuarioPrincipal principal) {
        return negocioResenaService.obtenerAdmin(principal);
    }

    /** Guarda o limpia (null/vacio) el link de resena; valida http/https y maximo 500. */
    @PutMapping("/resena")
    public ResenaResponse actualizarResena(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @RequestBody(required = false) ResenaRequest solicitud) {
        return negocioResenaService.actualizar(principal, solicitud);
    }
}
