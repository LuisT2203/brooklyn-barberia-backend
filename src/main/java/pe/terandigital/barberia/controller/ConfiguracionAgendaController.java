package pe.terandigital.barberia.controller;

import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pe.terandigital.barberia.security.UsuarioPrincipal;

import pe.terandigital.barberia.dto.AgendaConfiguracionRequest;
import pe.terandigital.barberia.dto.AgendaConfiguracionResponse;
import pe.terandigital.barberia.service.ConfiguracionAgendaService;
/** Configuración de agenda del negocio (solo rol DUENO). */
@RestController
@RequestMapping("/api/admin/agenda/configuracion")
public class ConfiguracionAgendaController {

    private final ConfiguracionAgendaService configuracionAgendaService;

    public ConfiguracionAgendaController(ConfiguracionAgendaService configuracionAgendaService) {
        this.configuracionAgendaService = configuracionAgendaService;
    }

    @GetMapping
    public AgendaConfiguracionResponse obtener(@AuthenticationPrincipal UsuarioPrincipal principal) {
        return configuracionAgendaService.obtener(principal);
    }

    @PutMapping
    public AgendaConfiguracionResponse actualizar(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @Valid @RequestBody AgendaConfiguracionRequest solicitud) {
        return configuracionAgendaService.actualizar(principal, solicitud);
    }
}
