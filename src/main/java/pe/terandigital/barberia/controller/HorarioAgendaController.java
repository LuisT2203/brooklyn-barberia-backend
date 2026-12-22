package pe.terandigital.barberia.controller;

import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pe.terandigital.barberia.security.UsuarioPrincipal;

import pe.terandigital.barberia.dto.HorariosRequest;
import pe.terandigital.barberia.dto.HorariosResponse;
import pe.terandigital.barberia.service.HorarioAgendaService;
/**
 * Horario semanal del negocio y de cada barbero (solo rol DUENO). El negocio y la pertenencia del
 * barbero salen siempre de la sesión.
 */
@RestController
@RequestMapping("/api/admin")
public class HorarioAgendaController {

    private final HorarioAgendaService horarioAgendaService;

    public HorarioAgendaController(HorarioAgendaService horarioAgendaService) {
        this.horarioAgendaService = horarioAgendaService;
    }

    @GetMapping("/horarios/negocio")
    public HorariosResponse obtenerNegocio(@AuthenticationPrincipal UsuarioPrincipal principal) {
        return horarioAgendaService.obtenerNegocio(principal);
    }

    @PutMapping("/horarios/negocio")
    public HorariosResponse reemplazarNegocio(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @Valid @RequestBody HorariosRequest solicitud) {
        return horarioAgendaService.reemplazarNegocio(principal, solicitud);
    }

    @GetMapping("/barberos/{id}/horarios")
    public HorariosResponse obtenerBarbero(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long id) {
        return horarioAgendaService.obtenerBarbero(principal, id);
    }

    @PutMapping("/barberos/{id}/horarios")
    public HorariosResponse reemplazarBarbero(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long id,
            @Valid @RequestBody HorariosRequest solicitud) {
        return horarioAgendaService.reemplazarBarbero(principal, id, solicitud);
    }
}
