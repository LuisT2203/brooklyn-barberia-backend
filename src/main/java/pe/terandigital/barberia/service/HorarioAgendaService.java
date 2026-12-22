package pe.terandigital.barberia.service;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.terandigital.barberia.security.UsuarioPrincipal;
import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.repository.BarberoRepository;
import pe.terandigital.barberia.exception.RecursoNoEncontradoException;
import pe.terandigital.barberia.exception.SolicitudInvalidaException;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.repository.NegocioRepository;

import pe.terandigital.barberia.dto.HorariosRequest;
import pe.terandigital.barberia.dto.HorariosResponse;
import pe.terandigital.barberia.dto.TramoHorarioDto;
import pe.terandigital.barberia.dto.TramoHorarioRequest;
import pe.terandigital.barberia.model.HorarioBarbero;
import pe.terandigital.barberia.model.HorarioNegocio;
import pe.terandigital.barberia.repository.HorarioBarberoRepository;
import pe.terandigital.barberia.repository.HorarioNegocioRepository;
/**
 * Horario semanal del negocio y de cada barbero. El PUT reemplaza todos los tramos en una sola
 * transacción. Reglas: día ISO 1..7, horaInicio &lt; horaFin y sin tramos superpuestos en el mismo
 * día (tocarse está permitido: 10:00–14:00 y 14:00–21:00 son válidos). Una lista vacía cierra
 * siempre.
 */
@Service
public class HorarioAgendaService {

    private static final String[] NOMBRES_DIA = {
            "", "lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo"
    };

    private record TramoValidado(int diaSemana, LocalTime horaInicio, LocalTime horaFin) {
    }

    private final HorarioNegocioRepository horarioNegocioRepository;
    private final HorarioBarberoRepository horarioBarberoRepository;
    private final BarberoRepository barberoRepository;
    private final NegocioRepository negocioRepository;
    private final UsuarioActualService usuarioActual;

    public HorarioAgendaService(
            HorarioNegocioRepository horarioNegocioRepository,
            HorarioBarberoRepository horarioBarberoRepository,
            BarberoRepository barberoRepository,
            NegocioRepository negocioRepository,
            UsuarioActualService usuarioActual) {
        this.horarioNegocioRepository = horarioNegocioRepository;
        this.horarioBarberoRepository = horarioBarberoRepository;
        this.barberoRepository = barberoRepository;
        this.negocioRepository = negocioRepository;
        this.usuarioActual = usuarioActual;
    }

    // ------------------------------------------------------------------ Negocio

    @Transactional(readOnly = true)
    public HorariosResponse obtenerNegocio(UsuarioPrincipal principal) {
        Long negocioId = usuarioActual.negocioIdActivo(principal);
        return listarNegocio(negocioId);
    }

    @Transactional
    public HorariosResponse reemplazarNegocio(UsuarioPrincipal principal, HorariosRequest solicitud) {
        Long negocioId = usuarioActual.negocioIdActivo(principal);
        Negocio negocio = cargarNegocio(negocioId);
        List<TramoValidado> validados = validarTramos(solicitud.tramos());

        horarioNegocioRepository.deleteByNegocioId(negocioId);
        horarioNegocioRepository.flush();

        List<HorarioNegocio> nuevos = new ArrayList<>(validados.size());
        for (TramoValidado tramo : validados) {
            nuevos.add(new HorarioNegocio(
                    negocio, tramo.diaSemana(), tramo.horaInicio(), tramo.horaFin()));
        }
        horarioNegocioRepository.saveAll(nuevos);
        horarioNegocioRepository.flush();
        return listarNegocio(negocioId);
    }

    // ------------------------------------------------------------------ Barbero

    @Transactional(readOnly = true)
    public HorariosResponse obtenerBarbero(UsuarioPrincipal principal, Long barberoId) {
        Long negocioId = usuarioActual.negocioIdActivo(principal);
        cargarBarberoDelNegocio(barberoId, negocioId);
        return listarBarbero(negocioId, barberoId);
    }

    @Transactional
    public HorariosResponse reemplazarBarbero(
            UsuarioPrincipal principal, Long barberoId, HorariosRequest solicitud) {
        Long negocioId = usuarioActual.negocioIdActivo(principal);
        Barbero barbero = cargarBarberoDelNegocio(barberoId, negocioId);
        Negocio negocio = cargarNegocio(negocioId);
        List<TramoValidado> validados = validarTramos(solicitud.tramos());

        horarioBarberoRepository.deleteByNegocioIdAndBarberoId(negocioId, barberoId);
        horarioBarberoRepository.flush();

        List<HorarioBarbero> nuevos = new ArrayList<>(validados.size());
        for (TramoValidado tramo : validados) {
            nuevos.add(new HorarioBarbero(
                    negocio, barbero, tramo.diaSemana(), tramo.horaInicio(), tramo.horaFin()));
        }
        horarioBarberoRepository.saveAll(nuevos);
        horarioBarberoRepository.flush();
        return listarBarbero(negocioId, barberoId);
    }

    // ------------------------------------------------------------------ Internos

    private HorariosResponse listarNegocio(Long negocioId) {
        List<TramoHorarioDto> tramos = horarioNegocioRepository
                .findByNegocioIdOrderByDiaSemanaAscHoraInicioAscIdAsc(negocioId).stream()
                .map(TramoHorarioDto::desde)
                .toList();
        return new HorariosResponse(tramos);
    }

    private HorariosResponse listarBarbero(Long negocioId, Long barberoId) {
        List<TramoHorarioDto> tramos = horarioBarberoRepository
                .findByNegocioIdAndBarberoIdOrderByDiaSemanaAscHoraInicioAscIdAsc(negocioId, barberoId).stream()
                .map(TramoHorarioDto::desde)
                .toList();
        return new HorariosResponse(tramos);
    }

    private Negocio cargarNegocio(Long negocioId) {
        return negocioRepository.findById(negocioId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Negocio no encontrado"));
    }

    private Barbero cargarBarberoDelNegocio(Long barberoId, Long negocioId) {
        return barberoRepository.findByIdAndNegocioId(barberoId, negocioId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Barbero no encontrado"));
    }

    /**
     * Valida los tramos (día 1..7, inicio &lt; fin, sin superposición en el mismo día) y los
     * devuelve ordenados por día y hora de inicio. Cualquier violación responde 400 con un mensaje
     * claro.
     */
    private List<TramoValidado> validarTramos(List<TramoHorarioRequest> tramos) {
        if (tramos == null) {
            throw new SolicitudInvalidaException("La lista de tramos es obligatoria");
        }
        List<TramoValidado> validados = new ArrayList<>(tramos.size());
        Map<Integer, List<TramoValidado>> porDia = new HashMap<>();
        for (TramoHorarioRequest tramo : tramos) {
            if (tramo == null || tramo.diaSemana() == null
                    || tramo.horaInicio() == null || tramo.horaFin() == null) {
                throw new SolicitudInvalidaException(
                        "Cada tramo necesita día de la semana, hora de inicio y hora de fin");
            }
            int dia = tramo.diaSemana();
            if (dia < 1 || dia > 7) {
                throw new SolicitudInvalidaException(
                        "El día de la semana debe estar entre 1 (lunes) y 7 (domingo)");
            }
            LocalTime inicio = tramo.horaInicio().withSecond(0).withNano(0);
            LocalTime fin = tramo.horaFin().withSecond(0).withNano(0);
            if (!inicio.isBefore(fin)) {
                throw new SolicitudInvalidaException("La hora de inicio debe ser anterior a la hora de fin ("
                        + NOMBRES_DIA[dia] + ")");
            }
            TramoValidado validado = new TramoValidado(dia, inicio, fin);
            validados.add(validado);
            porDia.computeIfAbsent(dia, clave -> new ArrayList<>()).add(validado);
        }

        for (Map.Entry<Integer, List<TramoValidado>> entrada : porDia.entrySet()) {
            List<TramoValidado> delDia = entrada.getValue();
            delDia.sort(Comparator.comparing(TramoValidado::horaInicio).thenComparing(TramoValidado::horaFin));
            for (int i = 1; i < delDia.size(); i++) {
                TramoValidado anterior = delDia.get(i - 1);
                TramoValidado actual = delDia.get(i);
                if (actual.horaInicio().isBefore(anterior.horaFin())) {
                    throw new SolicitudInvalidaException("Los tramos del " + NOMBRES_DIA[entrada.getKey()]
                            + " se superponen: ajusta las horas para que no se crucen");
                }
            }
        }

        validados.sort(Comparator.comparingInt(TramoValidado::diaSemana)
                .thenComparing(TramoValidado::horaInicio)
                .thenComparing(TramoValidado::horaFin));
        return validados;
    }
}
