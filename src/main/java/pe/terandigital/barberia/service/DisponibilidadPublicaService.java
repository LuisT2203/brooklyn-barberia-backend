package pe.terandigital.barberia.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.terandigital.barberia.model.Bloqueo;
import pe.terandigital.barberia.repository.BloqueoRepository;
import pe.terandigital.barberia.model.HorarioBarbero;
import pe.terandigital.barberia.repository.HorarioBarberoRepository;
import pe.terandigital.barberia.model.HorarioNegocio;
import pe.terandigital.barberia.repository.HorarioNegocioRepository;
import pe.terandigital.barberia.util.TiempoNegocio;
import pe.terandigital.barberia.repository.CitaRepository;
import pe.terandigital.barberia.util.CalculadoraDisponibilidad;
import pe.terandigital.barberia.model.Negocio;

/**
 * Disponibilidad con las reglas de la reserva pública (RN-02): usa la granularidad,
 * antelación mínima y horizonte del negocio, horarios del negocio y del barbero, bloqueos y
 * las citas activas reales (PENDIENTE, CONFIRMADA, EN_ATENCION). Permite excluir la propia
 * cita al reprogramar. Todo se calcula en hora local del negocio.
 */
@Service
public class DisponibilidadPublicaService {

    private final HorarioNegocioRepository horarioNegocioRepository;
    private final HorarioBarberoRepository horarioBarberoRepository;
    private final BloqueoRepository bloqueoRepository;
    private final CitaRepository citaRepository;

    public DisponibilidadPublicaService(
            HorarioNegocioRepository horarioNegocioRepository,
            HorarioBarberoRepository horarioBarberoRepository,
            BloqueoRepository bloqueoRepository,
            CitaRepository citaRepository) {
        this.horarioNegocioRepository = horarioNegocioRepository;
        this.horarioBarberoRepository = horarioBarberoRepository;
        this.bloqueoRepository = bloqueoRepository;
        this.citaRepository = citaRepository;
    }

    /**
     * Inicios disponibles (hora local) para un barbero, duración y fecha dados.
     * {@code excluirCitaId} se usa al reprogramar para que la propia cita no ocupe su horario.
     */
    @Transactional(readOnly = true)
    public List<LocalDateTime> calcular(
            Negocio negocio,
            Long barberoId,
            int duracionMin,
            LocalDate fecha,
            LocalDateTime ahoraLocal,
            Long excluirCitaId) {
        Long negocioId = negocio.getId();
        ZoneId zona = TiempoNegocio.zona(negocio.getZonaHoraria());

        List<CalculadoraDisponibilidad.Tramo> horarioNegocio = new ArrayList<>();
        for (HorarioNegocio h : horarioNegocioRepository
                .findByNegocioIdOrderByDiaSemanaAscHoraInicioAscIdAsc(negocioId)) {
            horarioNegocio.add(new CalculadoraDisponibilidad.Tramo(
                    h.getDiaSemana(), h.getHoraInicio(), h.getHoraFin()));
        }
        List<CalculadoraDisponibilidad.Tramo> horarioBarbero = new ArrayList<>();
        for (HorarioBarbero h : horarioBarberoRepository
                .findByNegocioIdAndBarberoIdOrderByDiaSemanaAscHoraInicioAscIdAsc(negocioId, barberoId)) {
            horarioBarbero.add(new CalculadoraDisponibilidad.Tramo(
                    h.getDiaSemana(), h.getHoraInicio(), h.getHoraFin()));
        }
        List<CalculadoraDisponibilidad.Bloqueo> bloqueos = bloqueoRepository
                .findByNegocioIdConBarbero(negocioId).stream()
                .map(b -> new CalculadoraDisponibilidad.Bloqueo(
                        TiempoNegocio.aLocal(b.getInicio(), zona),
                        TiempoNegocio.aLocal(b.getFin(), zona),
                        b.getBarbero() == null ? null : b.getBarbero().getId()))
                .toList();

        Instant desde = TiempoNegocio.aUtc(fecha.atStartOfDay(), zona);
        Instant hasta = TiempoNegocio.aUtc(fecha.plusDays(1).atStartOfDay(), zona);
        List<CalculadoraDisponibilidad.Intervalo> ocupados = citaRepository
                .buscarActivasQueSolapan(barberoId, CitaService.ESTADOS_ACTIVOS, desde, hasta).stream()
                .filter(c -> excluirCitaId == null || !excluirCitaId.equals(c.getId()))
                .map(c -> new CalculadoraDisponibilidad.Intervalo(
                        TiempoNegocio.aLocal(c.getInicio(), zona),
                        TiempoNegocio.aLocal(c.getFin(), zona)))
                .toList();

        CalculadoraDisponibilidad.Datos datos = new CalculadoraDisponibilidad.Datos(
                fecha,
                ahoraLocal,
                negocio.getGranularidadMin(),
                negocio.getAntelacionMinimaMin(),
                negocio.getHorizonteDias(),
                duracionMin,
                barberoId,
                horarioNegocio,
                horarioBarbero,
                bloqueos,
                ocupados);
        return CalculadoraDisponibilidad.calcular(datos);
    }
}
