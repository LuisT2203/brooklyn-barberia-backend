package pe.terandigital.barberia.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pe.terandigital.barberia.dto.AgendaEnVivoResponse;
import pe.terandigital.barberia.service.AgendaEnVivoService;

/**
 * Estado p�blico en vivo de la agenda por slug (sin sesi�n ni CSRF). Devuelve solo el estado
 * operativo de los barberos y horas estimadas; nunca nombres de clientes ni tokens. Respuesta
 * siempre {@code no-store} y con l�mite de consultas por IP.
 */
@RestController
@RequestMapping("/api/publico")
public class AgendaEnVivoController {

    private final AgendaEnVivoService agendaEnVivoService;

    public AgendaEnVivoController(AgendaEnVivoService agendaEnVivoService) {
        this.agendaEnVivoService = agendaEnVivoService;
    }

    @GetMapping("/b/{slug}/agenda-en-vivo")
    public ResponseEntity<AgendaEnVivoResponse> agendaEnVivo(
            @PathVariable String slug, HttpServletRequest request) {
        AgendaEnVivoResponse respuesta =
                agendaEnVivoService.obtener(slug, request.getRemoteAddr());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(respuesta);
    }
}
