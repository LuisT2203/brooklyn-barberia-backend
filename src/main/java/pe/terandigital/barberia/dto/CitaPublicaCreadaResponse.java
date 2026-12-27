package pe.terandigital.barberia.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;

import pe.terandigital.barberia.util.TiempoNegocio;
import pe.terandigital.barberia.model.Cita;

/**
 * Respuesta 201 de crear una reserva pública: incluye el {@code gestionToken} (link de gestión)
 * y los datos justos de la cita. No expone IDs internos de la cita, del cliente ni de la BD.
 * {@code tarjetaToken} solo se incluye cuando el cliente fue creado en esta misma solicitud
 * (para el botón "Ver mi tarjeta"); si el cliente ya existía, el campo no viaja.
 * {@code requiereVerificacionTelefono} es true cuando WhatsApp está habilitado con verificación,
 * el cliente aún no verificó su teléfono y se le acaba de enviar un código OTP.
 */
public record CitaPublicaCreadaResponse(
        String gestionToken,
        String estado,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm") LocalDateTime retencionHasta,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm") LocalDateTime inicio,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm") LocalDateTime fin,
        String servicioNombre,
        String barberoNombre,
        BigDecimal precio,
        int duracionMin,
        String clienteNombre,
        NegocioPublicoDto negocio,
        @JsonInclude(JsonInclude.Include.NON_NULL) String tarjetaToken,
        boolean requiereVerificacionTelefono) {

    public static CitaPublicaCreadaResponse desde(Cita cita, ZoneId zona) {
        return desde(cita, zona, null, false);
    }

    public static CitaPublicaCreadaResponse desde(Cita cita, ZoneId zona, String tarjetaToken) {
        return desde(cita, zona, tarjetaToken, false);
    }

    public static CitaPublicaCreadaResponse desde(
            Cita cita, ZoneId zona, String tarjetaToken, boolean requiereVerificacionTelefono) {
        return new CitaPublicaCreadaResponse(
                cita.getGestionToken(),
                cita.getEstado().name(),
                cita.getRetencionHasta() == null ? null : TiempoNegocio.aLocal(cita.getRetencionHasta(), zona),
                TiempoNegocio.aLocal(cita.getInicio(), zona),
                TiempoNegocio.aLocal(cita.getFin(), zona),
                cita.getServicioNombre(),
                cita.getBarbero().getNombre(),
                cita.getPrecio(),
                cita.getDuracionMin(),
                cita.getCliente().getNombre(),
                new NegocioPublicoDto(
                        cita.getNegocio().getSlug(),
                        cita.getNegocio().getNombre(),
                        cita.getNegocio().getDireccion(),
                        cita.getNegocio().getTelefono()),
                tarjetaToken,
                requiereVerificacionTelefono);
    }
}
