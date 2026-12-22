package pe.terandigital.barberia.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pe.terandigital.barberia.exception.NoAutenticadoException;
import pe.terandigital.barberia.security.UsuarioPrincipal;
import pe.terandigital.barberia.service.NegocioResenaService;
import pe.terandigital.barberia.dto.ResenaResponse;

import pe.terandigital.barberia.dto.BarberoPerfilResponse;
import pe.terandigital.barberia.service.BarberoService;
/**
 * Endpoints del barbero autenticado (/api/barbero/**, solo rol BARBERO). El barbero sale
 * exclusivamente de la sesión. La agenda real (/api/barbero/agenda) llega en la Tajada 4.
 */
@RestController
@RequestMapping("/api/barbero")
public class BarberoPerfilController {

    private final BarberoService barberoService;
    private final NegocioResenaService negocioResenaService;

    public BarberoPerfilController(
            BarberoService barberoService, NegocioResenaService negocioResenaService) {
        this.barberoService = barberoService;
        this.negocioResenaService = negocioResenaService;
    }

    @GetMapping("/perfil")
    public BarberoPerfilResponse perfil(@AuthenticationPrincipal UsuarioPrincipal principal) {
        if (principal == null) {
            throw new NoAutenticadoException();
        }
        return barberoService.obtenerPerfil(principal);
    }

    /** Link de resena del negocio (solo lectura; el barbero lo muestra al finalizar una cita). */
    @GetMapping("/negocio/resena")
    public ResenaResponse resena(@AuthenticationPrincipal UsuarioPrincipal principal) {
        return negocioResenaService.obtenerBarbero(principal);
    }
}
