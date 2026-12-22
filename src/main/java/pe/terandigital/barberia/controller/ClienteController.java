package pe.terandigital.barberia.controller;

import java.util.List;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import pe.terandigital.barberia.security.UsuarioPrincipal;

import pe.terandigital.barberia.dto.ClienteDetalleResponse;
import pe.terandigital.barberia.dto.ClienteEditarRequest;
import pe.terandigital.barberia.dto.ClienteRequest;
import pe.terandigital.barberia.dto.ClienteResponse;
import pe.terandigital.barberia.service.ClienteService;
/** Clientes del negocio (solo rol DUENO). */
@RestController
@RequestMapping("/api/admin/clientes")
public class ClienteController {

    private final ClienteService clienteService;

    public ClienteController(ClienteService clienteService) {
        this.clienteService = clienteService;
    }

    @GetMapping
    public List<ClienteResponse> listar(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @RequestParam(name = "buscar", required = false) String buscar) {
        return clienteService.listar(principal, buscar);
    }

    @PostMapping
    public ResponseEntity<ClienteResponse> crear(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @Valid @RequestBody ClienteRequest solicitud) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(clienteService.crear(principal, solicitud));
    }

    @GetMapping("/{id}")
    public ClienteDetalleResponse detalle(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long id) {
        return clienteService.detalle(principal, id);
    }

    @PutMapping("/{id}")
    public ClienteResponse actualizar(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long id,
            @Valid @RequestBody ClienteEditarRequest solicitud) {
        return clienteService.actualizar(principal, id, solicitud);
    }

    @PostMapping("/{id}/bloquear")
    public ClienteResponse bloquear(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long id) {
        return clienteService.bloquear(principal, id);
    }

    @PostMapping("/{id}/desbloquear")
    public ClienteResponse desbloquear(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long id) {
        return clienteService.desbloquear(principal, id);
    }
}
