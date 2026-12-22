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

import pe.terandigital.barberia.dto.AccesoBarberoRequest;
import pe.terandigital.barberia.dto.AccesoBarberoResponse;
import pe.terandigital.barberia.dto.BarberoRequest;
import pe.terandigital.barberia.dto.BarberoResponse;
import pe.terandigital.barberia.service.BarberoService;
/** CRUD de barberos y su acceso al panel (solo rol DUENO). */
@RestController
@RequestMapping("/api/admin/barberos")
public class BarberoController {

    private final BarberoService barberoService;

    public BarberoController(BarberoService barberoService) {
        this.barberoService = barberoService;
    }

    @GetMapping
    public List<BarberoResponse> listar(@AuthenticationPrincipal UsuarioPrincipal principal) {
        return barberoService.listar(principal);
    }

    @PostMapping
    public ResponseEntity<BarberoResponse> crear(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @Valid @RequestBody BarberoRequest solicitud) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(barberoService.crear(principal, solicitud));
    }

    @PutMapping("/{id}")
    public BarberoResponse actualizar(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long id,
            @Valid @RequestBody BarberoRequest solicitud) {
        return barberoService.actualizar(principal, id, solicitud);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminar(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long id) {
        barberoService.eliminar(principal, id);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{id}/acceso")
    public AccesoBarberoResponse guardarAcceso(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long id,
            @Valid @RequestBody AccesoBarberoRequest solicitud) {
        return barberoService.guardarAcceso(principal, id, solicitud);
    }
}
