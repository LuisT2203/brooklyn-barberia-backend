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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pe.terandigital.barberia.security.UsuarioPrincipal;

import pe.terandigital.barberia.dto.BloqueoRequest;
import pe.terandigital.barberia.dto.BloqueoResponse;
import pe.terandigital.barberia.service.BloqueoAgendaService;
/** Bloqueos de agenda (solo rol DUENO). Fechas en hora local del negocio, sin offset. */
@RestController
@RequestMapping("/api/admin/bloqueos")
public class BloqueoAgendaController {

    private final BloqueoAgendaService bloqueoAgendaService;

    public BloqueoAgendaController(BloqueoAgendaService bloqueoAgendaService) {
        this.bloqueoAgendaService = bloqueoAgendaService;
    }

    @GetMapping
    public List<BloqueoResponse> listar(@AuthenticationPrincipal UsuarioPrincipal principal) {
        return bloqueoAgendaService.listar(principal);
    }

    @PostMapping
    public ResponseEntity<BloqueoResponse> crear(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @Valid @RequestBody BloqueoRequest solicitud) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(bloqueoAgendaService.crear(principal, solicitud));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminar(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long id) {
        bloqueoAgendaService.eliminar(principal, id);
        return ResponseEntity.noContent().build();
    }
}
