package pe.terandigital.barberia.controller;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import pe.terandigital.barberia.dto.EstadisticasResponse;
import pe.terandigital.barberia.security.UsuarioPrincipal;
import pe.terandigital.barberia.service.EstadisticasService;

/**
 * Estadísticas del negocio (solo dueño, vía {@code /api/admin/**}). Las fechas son locales del
 * negocio en formato {@code YYYY-MM-DD}; si no se envían, se usa el mes en curso hasta hoy.
 */
@RestController
public class EstadisticasAdminController {

    private final EstadisticasService estadisticasService;

    public EstadisticasAdminController(EstadisticasService estadisticasService) {
        this.estadisticasService = estadisticasService;
    }

    @GetMapping("/api/admin/estadisticas")
    public EstadisticasResponse estadisticas(
            @AuthenticationPrincipal UsuarioPrincipal principal,
            @RequestParam(name = "desde", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(name = "hasta", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta) {
        return estadisticasService.obtener(principal, desde, hasta);
    }
}
