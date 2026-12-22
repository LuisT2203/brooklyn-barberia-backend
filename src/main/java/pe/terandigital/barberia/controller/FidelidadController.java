package pe.terandigital.barberia.controller;

import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import pe.terandigital.barberia.security.UsuarioPrincipal;

import pe.terandigital.barberia.config.SecurityConfig;
import pe.terandigital.barberia.dto.FidelidadConfigRequest;
import pe.terandigital.barberia.dto.FidelidadConfigResponse;
import pe.terandigital.barberia.dto.TarjetasAdminResponse;
import pe.terandigital.barberia.service.FidelidadService;
/**
 * Configuración de fidelidad y listas de tarjetas del dueño (solo rol DUENO por SecurityConfig).
 */
@RestController
@RequestMapping("/api/admin/fidelidad")
public class FidelidadController {

    private final FidelidadService fidelidadService;

    public FidelidadController(FidelidadService fidelidadService) {
        this.fidelidadService = fidelidadService;
    }

    @GetMapping
    public FidelidadConfigResponse obtener(@AuthenticationPrincipal UsuarioPrincipal principal) {
        return fidelidadService.obtenerConfig(principal);
    }

    @PutMapping
    public FidelidadConfigResponse actualizar(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @Valid @RequestBody FidelidadConfigRequest solicitud) {
        return fidelidadService.actualizarConfig(principal, solicitud);
    }

    @GetMapping("/tarjetas")
    public TarjetasAdminResponse tarjetas(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @RequestParam(name = "filtro", required = false) String filtro) {
        return fidelidadService.listarTarjetas(principal, filtro);
    }
}
