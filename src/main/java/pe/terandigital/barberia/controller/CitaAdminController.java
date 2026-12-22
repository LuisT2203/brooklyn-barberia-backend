package pe.terandigital.barberia.controller;

import java.time.LocalDate;
import java.util.List;

import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import pe.terandigital.barberia.security.UsuarioPrincipal;

import pe.terandigital.barberia.dto.AgendaAdminResponse;
import pe.terandigital.barberia.dto.CancelarCitaRequest;
import pe.terandigital.barberia.dto.CitaDto;
import pe.terandigital.barberia.dto.CrearCitaRequest;
import pe.terandigital.barberia.dto.DisponibilidadResponse;
import pe.terandigital.barberia.dto.ReprogramarCitaRequest;
import pe.terandigital.barberia.dto.ReservaPendienteDto;
import pe.terandigital.barberia.service.CitaService;
import pe.terandigital.barberia.service.ReservaPendienteService;
/**
 * Agenda, disponibilidad y citas del dueño (solo rol DUENO). Las fechas de agenda son
 * {@code YYYY-MM-DD} y las fechas-hora son hora local del negocio sin offset.
 */
@RestController
public class CitaAdminController {

    private final CitaService citaService;
    private final ReservaPendienteService reservaPendienteService;

    public CitaAdminController(
            CitaService citaService, ReservaPendienteService reservaPendienteService) {
        this.citaService = citaService;
        this.reservaPendienteService = reservaPendienteService;
    }

    @GetMapping("/api/admin/agenda")
    public AgendaAdminResponse agenda(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @RequestParam(name = "fecha", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha,
            @RequestParam(name = "barberoId", required = false) Long barberoId) {
        return citaService.agendaAdmin(principal, fecha, barberoId);
    }

    /** Reservas públicas PENDIENTE vigentes de todo el negocio (para avisos del panel). */
    @GetMapping("/api/admin/citas/pendientes")
    public List<ReservaPendienteDto> pendientes(
            @AuthenticationPrincipal UsuarioPrincipal principal) {
        return reservaPendienteService.pendientesAdmin(principal);
    }

    @GetMapping("/api/admin/disponibilidad")
    public DisponibilidadResponse disponibilidad(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @RequestParam(name = "fecha", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha,
            @RequestParam(name = "servicioId", required = false) Long servicioId,
            @RequestParam(name = "barberoId", required = false) Long barberoId) {
        return citaService.disponibilidadAdmin(principal, fecha, servicioId, barberoId);
    }

    @PostMapping("/api/admin/citas")
    public ResponseEntity<CitaDto> crear(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @Valid @RequestBody CrearCitaRequest solicitud) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(citaService.crear(principal, solicitud));
    }

    @PostMapping("/api/admin/citas/{id}/reprogramar")
    public CitaDto reprogramar(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long id,
            @Valid @RequestBody ReprogramarCitaRequest solicitud) {
        return citaService.reprogramar(principal, id, solicitud);
    }

    @PostMapping("/api/admin/citas/{id}/confirmar")
    public CitaDto confirmar(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long id) {
        return citaService.confirmar(principal, id);
    }

    @PostMapping("/api/admin/citas/{id}/aviso-no-llega")
    public CitaDto avisoNoLlega(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long id) {
        return citaService.avisoNoLlega(principal, id);
    }

    @PostMapping("/api/admin/citas/{id}/atender")
    public CitaDto atender(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long id) {
        return citaService.atender(principal, id);
    }

    @PostMapping("/api/admin/citas/{id}/finalizar")
    public CitaDto finalizar(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long id) {
        return citaService.finalizar(principal, id);
    }

    @PostMapping("/api/admin/citas/{id}/no-asistio")
    public CitaDto noAsistio(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long id) {
        return citaService.noAsistio(principal, id);
    }

    @PostMapping("/api/admin/citas/{id}/cancelar")
    public CitaDto cancelar(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long id,
            @Valid @RequestBody(required = false) CancelarCitaRequest solicitud) {
        return citaService.cancelar(principal, id, solicitud);
    }

    @PostMapping("/api/admin/citas/{id}/volver-a-espera")
    public CitaDto volverAEspera(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @PathVariable Long id) {
        return citaService.volverAEspera(principal, id);
    }
}
