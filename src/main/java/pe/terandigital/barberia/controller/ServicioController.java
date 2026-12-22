package pe.terandigital.barberia.controller;

import java.util.List;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pe.terandigital.barberia.security.UsuarioPrincipal;

import pe.terandigital.barberia.dto.ServicioRequest;
import pe.terandigital.barberia.dto.ServicioResponse;
import pe.terandigital.barberia.service.ServicioService;
/** CRUD de servicios del negocio (solo rol DUENO). */
@RestController
@RequestMapping("/api/admin/servicios")
public class ServicioController {

    private final ServicioService servicioService;

    public ServicioController(ServicioService servicioService) {
        this.servicioService = servicioService;
    }

    @GetMapping
    public List<ServicioResponse> listar(@AuthenticationPrincipal UsuarioPrincipal principal) {
        return servicioService.listar(principal);
    }

    @PostMapping
    public ResponseEntity<ServicioResponse> crear(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @Valid @RequestBody ServicioRequest solicitud) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(servicioService.crear(principal, solicitud));
    }

    @PutMapping("/{id}")
    public ServicioResponse actualizar(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long id,
            @Valid @RequestBody ServicioRequest solicitud) {
        return servicioService.actualizar(principal, id, solicitud);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminar(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long id) {
        servicioService.eliminar(principal, id);
        return ResponseEntity.noContent().build();
    }
}
