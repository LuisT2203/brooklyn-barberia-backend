package pe.terandigital.barberia.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pe.terandigital.barberia.dto.QuieroMiTarjetaRequest;
import pe.terandigital.barberia.dto.QuieroMiTarjetaResponse;
import pe.terandigital.barberia.dto.TarjetaPublicaResponse;
import pe.terandigital.barberia.service.TarjetaPublicaService;
/**
 * Endpoints públicos de la tarjeta de fidelidad (sin sesión ni CSRF; la seguridad permite
 * /api/publico/**). La IP para los límites es {@code request.getRemoteAddr()}, nunca
 * X-Forwarded-For. No se registran tokens en logs.
 */
@RestController
@RequestMapping("/api/publico")
public class TarjetaPublicaController {

    private final TarjetaPublicaService tarjetaPublicaService;

    public TarjetaPublicaController(TarjetaPublicaService tarjetaPublicaService) {
        this.tarjetaPublicaService = tarjetaPublicaService;
    }

    @GetMapping("/tarjetas/{token}")
    public ResponseEntity<TarjetaPublicaResponse> tarjeta(
            @PathVariable String token, HttpServletRequest request) {
        TarjetaPublicaResponse respuesta =
                tarjetaPublicaService.obtenerTarjeta(token, request.getRemoteAddr());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(respuesta);
    }

    @PostMapping("/b/{slug}/tarjeta")
    public ResponseEntity<QuieroMiTarjetaResponse> quieroMiTarjeta(
            @PathVariable String slug,
            @RequestBody(required = false) QuieroMiTarjetaRequest solicitud,
            HttpServletRequest request) {
        QuieroMiTarjetaResponse respuesta = tarjetaPublicaService.crearDesdePaginaPublica(
                slug, solicitud, request.getRemoteAddr());
        HttpStatus estado = respuesta.tarjetaToken() == null ? HttpStatus.OK : HttpStatus.CREATED;
        return ResponseEntity.status(estado).body(respuesta);
    }
}
