package pe.terandigital.barberia.dto;

import java.util.List;

/**
 * Listas de tarjetas para el panel del dueño (RF-FI-05): contadores de todos los filtros y la
 * lista filtrada. "Inactivo" = cliente sin cita no cancelada/expirada, sin sello y con alta
 * anterior a los últimos 60 días.
 */
public record TarjetasAdminResponse(
        String filtro,
        Contadores contadores,
        List<TarjetaClienteAdmin> tarjetas) {

    public record Contadores(
            int todos,
            int premioListo,
            int aUnSello,
            int inactivos) {
    }

    public record TarjetaClienteAdmin(
            Long clienteId,
            String nombre,
            String telefono,
            int sellosActuales,
            int sellosRequeridos,
            String premio,
            boolean premioListo,
            boolean programaActivo,
            boolean bloqueado,
            boolean inactivo,
            String tarjetaCodigo) {
    }
}
