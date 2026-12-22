package pe.terandigital.barberia.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pe.terandigital.barberia.dto.CatalogoPublicoResponse;
import pe.terandigital.barberia.service.CatalogoPublicoService;
/** Catálogo público del negocio (sin autenticación). */
@RestController
@RequestMapping("/api/publico")
public class CatalogoPublicoController {

    private final CatalogoPublicoService catalogoPublicoService;

    public CatalogoPublicoController(CatalogoPublicoService catalogoPublicoService) {
        this.catalogoPublicoService = catalogoPublicoService;
    }

    @GetMapping("/b/{slug}/catalogo")
    public CatalogoPublicoResponse catalogo(@PathVariable String slug) {
        return catalogoPublicoService.catalogo(slug);
    }
}
