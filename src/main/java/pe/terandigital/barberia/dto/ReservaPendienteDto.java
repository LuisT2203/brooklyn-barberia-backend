package pe.terandigital.barberia.dto;

import java.time.LocalDateTime;
import java.time.ZoneId;

import com.fasterxml.jackson.annotation.JsonFormat;

import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.util.TiempoNegocio;

/**
 * Reserva pública pendiente de confirmación visible para el dueño o el barbero en su panel.
 * No incluye teléfono ni datos internos: solo lo necesario para avisar y abrir/confirmar la cita.
 * Las fechas van en hora local del negocio (sin offset), como el resto de la API del panel.
 */
public record ReservaPendienteDto(
        Long id,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm") LocalDateTime inicio,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm") LocalDateTime fin,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm") LocalDateTime retencionHasta,
        String clienteNombre,
        String servicioNombre,
        String barberoNombre) {

    public static ReservaPendienteDto desde(Cita cita, ZoneId zona) {
        return new ReservaPendienteDto(
                cita.getId(),
                TiempoNegocio.aLocal(cita.getInicio(), zona),
                TiempoNegocio.aLocal(cita.getFin(), zona),
                cita.getRetencionHasta() == null ? null : TiempoNegocio.aLocal(cita.getRetencionHasta(), zona),
                cita.getCliente() != null ? cita.getCliente().getNombre() : null,
                cita.getServicioNombre(),
                cita.getBarbero() != null ? cita.getBarbero().getNombre() : null);
    }
}
