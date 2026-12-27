package pe.terandigital.barberia.controller;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import pe.terandigital.barberia.dto.CancelarPublicoRequest;
import pe.terandigital.barberia.dto.CitaPublicaCreadaResponse;
import pe.terandigital.barberia.dto.CitaPublicaDetalleResponse;
import pe.terandigital.barberia.dto.CrearReservaPublicaRequest;
import pe.terandigital.barberia.dto.DisponibilidadPublicaResponse;
import pe.terandigital.barberia.dto.ReprogramarPublicoRequest;
import pe.terandigital.barberia.dto.VerificarTelefonoRequest;
import pe.terandigital.barberia.service.ReservaPublicaService;
import pe.terandigital.barberia.util.CalendarioIcs;
/**
 * Endpoints públicos de reserva y gestión por token (sin sesión ni CSRF; la seguridad los
 * permite bajo /api/publico/**). La IP para los límites de uso es {@code request.getRemoteAddr()},
 * igual que el login; nunca se confía en X-Forwarded-For.
 */
@RestController
@RequestMapping("/api/publico")
public class ReservaPublicaController {

    private final ReservaPublicaService reservaPublicaService;

    public ReservaPublicaController(ReservaPublicaService reservaPublicaService) {
        this.reservaPublicaService = reservaPublicaService;
    }

    @GetMapping("/b/{slug}/disponibilidad")
    public DisponibilidadPublicaResponse disponibilidad(
            @PathVariable String slug,
            @RequestParam(required = false) LocalDate fecha,
            @RequestParam(required = false) Long servicioId,
            @RequestParam(required = false) Long barberoId,
            HttpServletRequest request) {
        return reservaPublicaService.disponibilidadPublica(
                slug, fecha, servicioId, barberoId, request.getRemoteAddr());
    }

    @PostMapping("/b/{slug}/citas")
    public ResponseEntity<CitaPublicaCreadaResponse> crear(
            @PathVariable String slug,
            @RequestBody(required = false) CrearReservaPublicaRequest solicitud,
            HttpServletRequest request) {
        CitaPublicaCreadaResponse creada = reservaPublicaService.crearReservaPublica(
                slug, solicitud, request.getRemoteAddr());
        return ResponseEntity.status(HttpStatus.CREATED).body(creada);
    }

    @GetMapping("/citas/{token}")
    public CitaPublicaDetalleResponse detalle(@PathVariable String token, HttpServletRequest request) {
        return reservaPublicaService.obtenerCitaPublica(token, request.getRemoteAddr());
    }

    @GetMapping("/citas/{token}/disponibilidad")
    public DisponibilidadPublicaResponse disponibilidadGestion(
            @PathVariable String token,
            @RequestParam(required = false) LocalDate fecha,
            HttpServletRequest request) {
        return reservaPublicaService.disponibilidadGestion(token, fecha, request.getRemoteAddr());
    }

    @PostMapping("/citas/{token}/reprogramar")
    public CitaPublicaDetalleResponse reprogramar(
            @PathVariable String token,
            @RequestBody(required = false) ReprogramarPublicoRequest solicitud,
            HttpServletRequest request) {
        return reservaPublicaService.reprogramarPublica(token, solicitud, request.getRemoteAddr());
    }

    @PostMapping("/citas/{token}/cancelar")
    public CitaPublicaDetalleResponse cancelar(
            @PathVariable String token,
            @RequestBody(required = false) CancelarPublicoRequest solicitud,
            HttpServletRequest request) {
        return reservaPublicaService.cancelarPublica(token, solicitud, request.getRemoteAddr());
    }

    @PostMapping("/citas/{token}/verificar-telefono")
    public CitaPublicaDetalleResponse verificarTelefono(
            @PathVariable String token,
            @RequestBody(required = false) VerificarTelefonoRequest solicitud,
            HttpServletRequest request) {
        return reservaPublicaService.verificarTelefonoPublico(token, solicitud, request.getRemoteAddr());
    }

    @PostMapping("/citas/{token}/reenviar-codigo")
    public CitaPublicaDetalleResponse reenviarCodigo(
            @PathVariable String token,
            HttpServletRequest request) {
        return reservaPublicaService.reenviarCodigoPublico(token, request.getRemoteAddr());
    }

    @GetMapping(value = "/citas/{token}/calendario.ics", produces = "text/calendar; charset=utf-8")
    public ResponseEntity<byte[]> calendario(@PathVariable String token, HttpServletRequest request) {
        String baseUrl = org.springframework.web.servlet.support.ServletUriComponentsBuilder
                .fromCurrentContextPath().build().toUriString();
        CalendarioIcs.Resultado resultado =
                reservaPublicaService.calendarioIcs(token, request.getRemoteAddr(), baseUrl);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("text/calendar; charset=utf-8"))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + resultado.nombreArchivo() + "\"")
                .cacheControl(CacheControl.noStore())
                .body(resultado.contenido().getBytes(StandardCharsets.UTF_8));
    }
}
