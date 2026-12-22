package pe.terandigital.barberia.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pe.terandigital.barberia.security.UsuarioPrincipal;

import pe.terandigital.barberia.dto.BuscarTarjetaRequest;
import pe.terandigital.barberia.dto.SelloOperacionResponse;
import pe.terandigital.barberia.dto.ServicioBarberoDto;
import pe.terandigital.barberia.dto.TarjetaBuscadaBarberoResponse;
import pe.terandigital.barberia.dto.VisitaBarberoRequest;
import pe.terandigital.barberia.service.SelloService;
/**
 * Escaneo y registro de visitas desde el acceso del barbero (solo rol BARBERO). El barbero
 * sale de la sesión; el DTO de búsqueda es acotado (sin teléfono, notas, token, código ni
 * historial) y no puede ajustar, canjear, rotar ni configurar fidelidad.
 */
@RestController
@RequestMapping("/api/barbero")
public class SelloBarberoController {

    private final SelloService selloService;

    public SelloBarberoController(SelloService selloService) {
        this.selloService = selloService;
    }

    @PostMapping("/tarjetas/buscar")
    public TarjetaBuscadaBarberoResponse buscar(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @RequestBody(required = false) BuscarTarjetaRequest solicitud) {
        return selloService.buscarBarbero(principal, solicitud);
    }

    /** Servicios activos del barbero autenticado para el selector opcional de "Registrar visita". */
    @org.springframework.web.bind.annotation.GetMapping("/servicios")
    public java.util.List<ServicioBarberoDto> servicios(
            @AuthenticationPrincipal UsuarioPrincipal principal) {
        return selloService.serviciosDelBarbero(principal);
    }

    @PostMapping("/clientes/{id}/visitas")
    public ResponseEntity<SelloOperacionResponse> registrarVisita(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long id,
            @RequestBody(required = false) VisitaBarberoRequest solicitud) {
        SelloOperacionResponse respuesta = selloService.registrarVisitaBarbero(principal, id, solicitud);
        return ResponseEntity.status(respuesta.replay() ? HttpStatus.OK : HttpStatus.CREATED).body(respuesta);
    }
}
