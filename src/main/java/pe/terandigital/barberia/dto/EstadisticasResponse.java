package pe.terandigital.barberia.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import pe.terandigital.barberia.model.EstadoCita;
import pe.terandigital.barberia.model.OrigenCita;

/**
 * Estadísticas del negocio para el rango local inclusivo [desde, hasta]. Todo se calcula con las
 * citas del rango (por su fecha de inicio) y los eventos de fidelidad creados en el rango.
 *
 * <p>{@code resumen.ingresosTotales} es la facturación bruta estimada: suma del precio snapshot
 * ({@code cita.precio}) de las citas COMPLETADA. No incluye visitas sin cita, descuentos,
 * propinas ni medios de pago porque el sistema todavía no los registra.
 */
public record EstadisticasResponse(
        LocalDate desde,
        LocalDate hasta,
        String zonaHoraria,
        String moneda,
        Instant generadoEn,
        Resumen resumen,
        Fidelidad fidelidad,
        List<Dia> serieDiaria,
        List<Servicio> porServicio,
        List<Barbero> porBarbero,
        List<Estado> porEstado,
        List<Origen> porOrigen,
        List<DiaSemana> porDiaSemana,
        List<Hora> porHora,
        List<Cliente> topClientes) {

    /** Indicadores del rango completo. Las tasas se calculan en el frontend con los conteos. */
    public record Resumen(
            BigDecimal ingresosTotales,
            long serviciosCompletados,
            BigDecimal ticketPromedio,
            long citasTotales,
            long citasCanceladas,
            long citasNoAsistio,
            long clientesAtendidos,
            long clientesNuevos,
            long clientesRecurrentes,
            long reservasPublicas,
            long reservasManuales) {
    }

    /** Movimientos de sellos registrados en el rango (por {@code evento_sello.creado_en}). */
    public record Fidelidad(
            long sellosOtorgados,
            long sellosDescontados,
            long visitasRegistradas,
            long premiosCanjeados) {
    }

    /** Un punto por fecha local del rango, incluso si no tuvo citas. */
    public record Dia(LocalDate fecha, long citas, long completadas, BigDecimal ingresos) {
    }

    /** Servicios realizados (solo citas COMPLETADA), ordenados por ingresos descendentes. */
    public record Servicio(String servicio, long completadas, BigDecimal ingresos) {
    }

    /** Desempeño por barbero con citas en el rango, ordenado por ingresos descendentes. */
    public record Barbero(
            Long barberoId,
            String barberoNombre,
            long citasTotales,
            long completadas,
            long canceladas,
            long noAsistio,
            BigDecimal ingresos,
            BigDecimal ticketPromedio) {
    }

    /** Conteo de citas por estado (incluye todos los estados, aunque queden en cero). */
    public record Estado(EstadoCita estado, long cantidad) {
    }

    /** Conteo de citas por origen (incluye ADMIN y PUBLICA, aunque queden en cero). */
    public record Origen(OrigenCita origen, long cantidad) {
    }

    /** Citas agendadas por día de la semana: LUN, MAR, MIE, JUE, VIE, SAB, DOM. */
    public record DiaSemana(String dia, long citas) {
    }

    /** Horas locales con citas agendadas, ordenadas de 00:00 a 23:00. */
    public record Hora(String hora, long citas) {
    }

    /** Top de clientes por citas completadas en el rango (máximo 5). */
    public record Cliente(Long clienteId, String nombre, long completadas, BigDecimal ingresos) {
    }
}
