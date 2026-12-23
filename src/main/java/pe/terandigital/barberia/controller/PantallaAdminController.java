package pe.terandigital.barberia.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pe.terandigital.barberia.security.UsuarioPrincipal;

import pe.terandigital.barberia.config.SecurityConfig;
import pe.terandigital.barberia.dto.PantallaConfigRequest;
import pe.terandigital.barberia.dto.PantallaConfigResponse;
import pe.terandigital.barberia.dto.PantallaEnlaceResponse;
import pe.terandigital.barberia.dto.PantallaVincularRequest;
import pe.terandigital.barberia.service.PantallaService;
/**
 * Configuración de la pantalla TV del dueño (solo rol DUENO por SecurityConfig, con CSRF).
 * Nunca devuelve el token ni su hash; {@code POST /enlace} es la única respuesta que muestra el
 * token una vez dentro de {@code urlTv}.
 */
@RestController
@RequestMapping("/api/admin/pantalla")
public class PantallaAdminController {

    private final PantallaService pantallaService;

    public PantallaAdminController(PantallaService pantallaService) {
        this.pantallaService = pantallaService;
    }

    @GetMapping
    public PantallaConfigResponse obtener(@AuthenticationPrincipal UsuarioPrincipal principal) {
        return pantallaService.obtenerAdmin(principal);
    }

    @PutMapping
    public PantallaConfigResponse actualizar(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @RequestBody(required = false) PantallaConfigRequest solicitud) {
        return pantallaService.actualizarConfig(principal, solicitud);
    }

    @PostMapping("/enlace")
    public PantallaEnlaceResponse rotarEnlace(@AuthenticationPrincipal UsuarioPrincipal principal) {
        return pantallaService.rotarEnlace(principal);
    }

    @PostMapping("/vincular")
    public PantallaConfigResponse vincular(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @RequestBody(required = false) PantallaVincularRequest solicitud) {
        return pantallaService.vincularTv(principal, solicitud);
    }
}
