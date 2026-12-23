package pe.terandigital.barberia.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pe.terandigital.barberia.dto.PantallaPublicaResponse;
import pe.terandigital.barberia.dto.PantallaVinculacionEstadoResponse;
import pe.terandigital.barberia.dto.PantallaVinculacionResponse;
import pe.terandigital.barberia.service.PantallaService;
/**
 * Endpoint público de la pantalla TV por token (sin sesión ni CSRF; la seguridad permite
 * /api/publico/**). La IP para el límite de consultas es {@code request.getRemoteAddr()}.
 * Token inválido o pantalla inactiva → 404 genérico. Respuesta siempre {@code no-store}.
 */
@RestController
@RequestMapping("/api/publico")
public class PantallaPublicaController {

    private final PantallaService pantallaService;

    public PantallaPublicaController(PantallaService pantallaService) {
        this.pantallaService = pantallaService;
    }

    @GetMapping("/tv/{token}")
    public ResponseEntity<PantallaPublicaResponse> tv(
            @PathVariable String token, HttpServletRequest request) {
        PantallaPublicaResponse respuesta =
                pantallaService.obtenerPublica(token, request.getRemoteAddr());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(respuesta);
    }

    @PostMapping("/tv/vinculaciones")
    public ResponseEntity<PantallaVinculacionResponse> crearVinculacion(HttpServletRequest request) {
        PantallaVinculacionResponse respuesta =
                pantallaService.crearVinculacionTv(request.getRemoteAddr());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(respuesta);
    }

    @GetMapping("/tv/vinculaciones/{solicitudToken}")
    public ResponseEntity<PantallaVinculacionEstadoResponse> estadoVinculacion(
            @PathVariable String solicitudToken, HttpServletRequest request) {
        PantallaVinculacionEstadoResponse respuesta =
                pantallaService.consultarVinculacionTv(solicitudToken, request.getRemoteAddr());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(respuesta);
    }
}
