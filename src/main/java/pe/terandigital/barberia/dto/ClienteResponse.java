package pe.terandigital.barberia.dto;

import java.time.LocalDateTime;
import java.time.ZoneId;

import com.fasterxml.jackson.annotation.JsonFormat;

import pe.terandigital.barberia.util.TiempoNegocio;

import pe.terandigital.barberia.model.Cliente;
/** Cliente del negocio tal como lo expone el panel del dueño (timestamps en hora local). */
public record ClienteResponse(
        Long id,
        String nombre,
        String telefono,
        String notas,
        boolean bloqueado,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm") LocalDateTime bloqueadoEn,
        int noShowTotal,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm") LocalDateTime ultimoNoShowEn,
        long citasCount,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm") LocalDateTime creadoEn,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm") LocalDateTime actualizadoEn) {

    public static ClienteResponse desde(Cliente cliente, long citasCount, ZoneId zona) {
        return new ClienteResponse(
                cliente.getId(),
                cliente.getNombre(),
                cliente.getTelefonoE164(),
                cliente.getNotas(),
                cliente.estaBloqueado(),
                aLocal(cliente.getBloqueadoEn(), zona),
                cliente.getNoShowTotal() == null ? 0 : cliente.getNoShowTotal(),
                aLocal(cliente.getUltimoNoShowEn(), zona),
                citasCount,
                aLocal(cliente.getCreadoEn(), zona),
                aLocal(cliente.getActualizadoEn(), zona));
    }

    public static LocalDateTime aLocal(java.time.Instant instante, ZoneId zona) {
        return instante == null ? null : TiempoNegocio.aLocal(instante, zona);
    }
}
