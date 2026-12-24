package pe.terandigital.barberia.dto;

import pe.terandigital.barberia.model.Negocio;

import pe.terandigital.barberia.model.Pantalla;
import pe.terandigital.barberia.util.YouTubeUrl;
/**
 * Configuración de la pantalla TV que ve y edita el dueño. Nunca incluye el token ni su hash:
 * solo si hay un enlace activo ({@code tieneEnlace}).
 */
public record PantallaConfigResponse(
        Long id,
        String nombre,
        boolean activa,
        boolean modoLigero,
        String youtubeUrl,
        YouTubeDto youtube,
        boolean tieneEnlace) {

    public record YouTubeDto(String tipo, String id) {
    }

    public static PantallaConfigResponse desde(Pantalla pantalla) {
        YouTubeUrl.Resultado video = pantalla.getYoutubeUrl() == null
                ? null
                : YouTubeUrl.parsear(pantalla.getYoutubeUrl());
        return new PantallaConfigResponse(
                pantalla.getId(),
                pantalla.getNombre(),
                pantalla.isActiva(),
                pantalla.isModoLigero(),
                pantalla.getYoutubeUrl(),
                video == null ? null : new YouTubeDto(video.tipo(), video.id()),
                pantalla.getTokenHash() != null);
    }
}
