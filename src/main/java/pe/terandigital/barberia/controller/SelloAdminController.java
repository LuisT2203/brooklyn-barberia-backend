package pe.terandigital.barberia.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pe.terandigital.barberia.security.UsuarioPrincipal;

import pe.terandigital.barberia.dto.AjusteSellosRequest;
import pe.terandigital.barberia.dto.BuscarTarjetaRequest;
import pe.terandigital.barberia.dto.CanjearRequest;
import pe.terandigital.barberia.dto.RegistrarVisitaRequest;
import pe.terandigital.barberia.dto.RotarTarjetaResponse;
import pe.terandigital.barberia.dto.SelloOperacionResponse;
import pe.terandigital.barberia.dto.SellosClienteResponse;
import pe.terandigital.barberia.dto.TarjetaBuscadaAdminResponse;
import pe.terandigital.barberia.service.SelloService;
/**
 * Sellos y tarjeta desde el panel del dueño (solo rol DUENO): historial con actor, visitas sin
 * cita, ajustes manuales, canje, rotación de acceso y búsqueda por token/código. Los POST usan
 * body (nunca tokens en query string).
 */
@RestController
@RequestMapping("/api/admin")
public class SelloAdminController {

    private final SelloService selloService;

    public SelloAdminController(SelloService selloService) {
        this.selloService = selloService;
    }

    @GetMapping("/clientes/{id}/sellos")
    public SellosClienteResponse historial(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long id) {
        return selloService.historial(principal, id);
    }

    @PostMapping("/clientes/{id}/visitas")
    public ResponseEntity<SelloOperacionResponse> registrarVisita(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long id,
            @RequestBody(required = false) RegistrarVisitaRequest solicitud) {
        SelloOperacionResponse respuesta = selloService.registrarVisitaAdmin(principal, id, solicitud);
        return ResponseEntity.status(respuesta.replay() ? HttpStatus.OK : HttpStatus.CREATED).body(respuesta);
    }

    @PostMapping("/clientes/{id}/sellos")
    public ResponseEntity<SelloOperacionResponse> ajustar(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long id,
            @RequestBody(required = false) AjusteSellosRequest solicitud) {
        SelloOperacionResponse respuesta = selloService.ajustar(principal, id, solicitud);
        return ResponseEntity.status(HttpStatus.CREATED).body(respuesta);
    }

    @PostMapping("/clientes/{id}/canjear")
    public SelloOperacionResponse canjear(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long id,
            @RequestBody(required = false) CanjearRequest solicitud) {
        return selloService.canjear(principal, id, solicitud);
    }

    @PostMapping("/clientes/{id}/tarjeta/rotar")
    public RotarTarjetaResponse rotar(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long id) {
        return selloService.rotar(principal, id);
    }

    @PostMapping("/tarjetas/buscar")
    public TarjetaBuscadaAdminResponse buscar(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @RequestBody(required = false) BuscarTarjetaRequest solicitud) {
        return selloService.buscarAdmin(principal, solicitud);
    }
}
