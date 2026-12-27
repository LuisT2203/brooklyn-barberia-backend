package pe.terandigital.barberia.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;

import pe.terandigital.barberia.util.TiempoNegocio;
import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.model.EstadoCita;

/**
 * Detalle público de una cita obtenida por su token de gestión (también es la respuesta de
 * reprogramar, cancelar, verificar teléfono y reenviar código). No incluye teléfono ni IDs
 * internos; {@code retencionHasta} solo se envía mientras la cita está PENDIENTE.
 * {@code puedeReprogramar} y {@code puedeCancelar} se calculan con la ventana de autogestión
 * del negocio (RN-07). {@code telefonoVerificado} indica si el cliente ya verificó su teléfono y
 * {@code requiereVerificacionTelefono} si debe verificarlo para que el negocio confirme esta
 * cita PENDIENTE.
 */
public record CitaPublicaDetalleResponse(
        NegocioPublicoDto negocio,
        String clienteNombre,
        String servicioNombre,
        String barberoNombre,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm") LocalDateTime inicio,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm") LocalDateTime fin,
        EstadoCita estado,
        BigDecimal precio,
        int duracionMin,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm") LocalDateTime retencionHasta,
        boolean puedeReprogramar,
        boolean puedeCancelar,
        boolean telefonoVerificado,
        boolean requiereVerificacionTelefono) {

    public static CitaPublicaDetalleResponse desde(Cita cita, ZoneId zona, boolean dentroDeVentana) {
        return desde(cita, zona, dentroDeVentana, false);
    }

    public static CitaPublicaDetalleResponse desde(
            Cita cita, ZoneId zona, boolean dentroDeVentana, boolean verificacionActiva) {
        boolean activa = cita.getEstado() == EstadoCita.PENDIENTE
                || cita.getEstado() == EstadoCita.CONFIRMADA;
        boolean puede = activa && dentroDeVentana;
        LocalDateTime retencion = cita.getEstado() == EstadoCita.PENDIENTE && cita.getRetencionHasta() != null
                ? TiempoNegocio.aLocal(cita.getRetencionHasta(), zona)
                : null;
        boolean telefonoVerificado = cita.getCliente() != null
                && cita.getCliente().getTelefonoVerificadoEn() != null;
        boolean requiereVerificacion = verificacionActiva
                && !telefonoVerificado
                && cita.getCliente() != null
                && !cita.getCliente().estaOptOutMensajes()
                && cita.getEstado() == EstadoCita.PENDIENTE;
        return new CitaPublicaDetalleResponse(
                new NegocioPublicoDto(
                        cita.getNegocio().getSlug(),
                        cita.getNegocio().getNombre(),
                        cita.getNegocio().getDireccion(),
                        cita.getNegocio().getTelefono()),
                cita.getCliente().getNombre(),
                cita.getServicioNombre(),
                cita.getBarbero().getNombre(),
                TiempoNegocio.aLocal(cita.getInicio(), zona),
                TiempoNegocio.aLocal(cita.getFin(), zona),
                cita.getEstado(),
                cita.getPrecio(),
                cita.getDuracionMin(),
                retencion,
                puede,
                puede,
                telefonoVerificado,
                requiereVerificacion);
    }
}
