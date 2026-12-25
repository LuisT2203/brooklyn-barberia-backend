package pe.terandigital.barberia.dto;

import java.util.List;

/**
 * Estado p�blico en vivo de la agenda de hoy por barbero (libre, atendiendo, ocupado, en pausa
 * o fuera de horario). No incluye nombres de clientes, tel�fonos, servicios, notas, tokens ni
 * IDs de citas: solo el estado operativo y horas estimadas.
 */
public record AgendaEnVivoResponse(
        String fecha,
        String horaActual,
        boolean abierto,
        boolean agendaPublicaActiva,
        List<BarberoEnVivoDto> barberos) {

    public record BarberoEnVivoDto(
            Long id,
            String nombre,
            String estado,
            boolean disponibleAhora,
            String ocupadoHasta,
            String proximaCita,
            Integer progreso) {
    }
}
