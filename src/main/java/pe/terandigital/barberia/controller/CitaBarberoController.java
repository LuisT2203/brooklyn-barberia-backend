package pe.terandigital.barberia.controller;

import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import pe.terandigital.barberia.security.UsuarioPrincipal;

import pe.terandigital.barberia.dto.AgendaBarberoResponse;
import pe.terandigital.barberia.dto.CitaDto;
import pe.terandigital.barberia.dto.ReservaPendienteDto;
import pe.terandigital.barberia.service.CitaService;
import pe.terandigital.barberia.service.ReservaPendienteService;
/**
 * Agenda y acciones del barbero autenticado (solo rol BARBERO). El barbero_id sale siempre de la
 * sesión; cualquier parámetro {@code barberoId} que llegue por query se ignora. Si la cita es de
 * otro barbero se responde 404 sin revelar su existencia. Puede confirmar sus propias citas
 * PENDIENTE y operar sus citas confirmadas/en atención (aviso, atender, finalizar, no asistió);
 * no puede crear, reprogramar, cancelar ni devolver a espera.
 */
@RestController
@RequestMapping("/api/barbero")
public class CitaBarberoController {

    private final CitaService citaService;
    private final ReservaPendienteService reservaPendienteService;

    public CitaBarberoController(
            CitaService citaService, ReservaPendienteService reservaPendienteService) {
        this.citaService = citaService;
        this.reservaPendienteService = reservaPendienteService;
    }

    @GetMapping("/agenda")
    public AgendaBarberoResponse agenda(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @RequestParam(name = "fecha", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha) {
        return citaService.agendaBarbero(principal, fecha);
    }

    /** Reservas públicas PENDIENTE vigentes del propio barbero (para avisos de su agenda). */
    @GetMapping("/citas/pendientes")
    public List<ReservaPendienteDto> pendientes(
            @AuthenticationPrincipal UsuarioPrincipal principal) {
        return reservaPendienteService.pendientesBarbero(principal);
    }

    @PostMapping("/citas/{id}/confirmar")
    public CitaDto confirmar(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long id) {
        return citaService.confirmarBarbero(principal, id);
    }

    @PostMapping("/citas/{id}/aviso-no-llega")
    public CitaDto avisoNoLlega(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long id) {
        return citaService.avisoNoLlegaBarbero(principal, id);
    }

    @PostMapping("/citas/{id}/atender")
    public CitaDto atender(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long id) {
        return citaService.atenderBarbero(principal, id);
    }

    @PostMapping("/citas/{id}/finalizar")
    public CitaDto finalizar(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long id) {
        return citaService.finalizarBarbero(principal, id);
    }

    @PostMapping("/citas/{id}/no-asistio")
    public CitaDto noAsistio(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long id) {
        return citaService.noAsistioBarbero(principal, id);
    }
}
