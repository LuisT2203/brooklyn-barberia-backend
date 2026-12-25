package pe.terandigital.barberia.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.terandigital.barberia.config.LimitesPublicos;
import pe.terandigital.barberia.dto.AgendaEnVivoResponse;
import pe.terandigital.barberia.exception.NegocioNoEncontradoException;
import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.model.Bloqueo;
import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.model.EstadoCita;
import pe.terandigital.barberia.model.HorarioBarbero;
import pe.terandigital.barberia.model.HorarioNegocio;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.repository.BarberoRepository;
import pe.terandigital.barberia.repository.BloqueoRepository;
import pe.terandigital.barberia.repository.CitaRepository;
import pe.terandigital.barberia.repository.HorarioBarberoRepository;
import pe.terandigital.barberia.repository.HorarioNegocioRepository;
import pe.terandigital.barberia.repository.NegocioRepository;
import pe.terandigital.barberia.util.TiempoNegocio;

/**
 * Agenda en vivo p�blica para la web: reutiliza la misma fuente que la pantalla TV
 * (citas de hoy en CONFIRMADA o EN_ATENCION, barberos activos y horario real), pero sin token
 * ni datos de clientes. El estado se calcula por barbero con la hora local del negocio.
 */
@Service
public class AgendaEnVivoService {

    private static final DateTimeFormatter FORMATO_HORA = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");
    private static final Set<EstadoCita> ESTADOS_VISIBLES =
            Set.of(EstadoCita.CONFIRMADA, EstadoCita.EN_ATENCION);

    private final NegocioRepository negocioRepository;
    private final BarberoRepository barberoRepository;
    private final HorarioNegocioRepository horarioNegocioRepository;
    private final HorarioBarberoRepository horarioBarberoRepository;
    private final BloqueoRepository bloqueoRepository;
    private final CitaRepository citaRepository;
    private final LimitesPublicos limites;
    private final Clock reloj;

    public AgendaEnVivoService(
            NegocioRepository negocioRepository,
            BarberoRepository barberoRepository,
            HorarioNegocioRepository horarioNegocioRepository,
            HorarioBarberoRepository horarioBarberoRepository,
            BloqueoRepository bloqueoRepository,
            CitaRepository citaRepository,
            LimitesPublicos limites,
            Clock reloj) {
        this.negocioRepository = negocioRepository;
        this.barberoRepository = barberoRepository;
        this.horarioNegocioRepository = horarioNegocioRepository;
        this.horarioBarberoRepository = horarioBarberoRepository;
        this.bloqueoRepository = bloqueoRepository;
        this.citaRepository = citaRepository;
        this.limites = limites;
        this.reloj = reloj;
    }

    @Transactional(readOnly = true)
    public AgendaEnVivoResponse obtener(String slug, String ip) {
        limites.exigirConsulta(ip);

        Negocio negocio = negocioRepository.findBySlug(slug)
                .orElseThrow(NegocioNoEncontradoException::new);
        Long negocioId = negocio.getId();
        ZoneId zona = TiempoNegocio.zona(negocio.getZonaHoraria());
        Instant ahora = reloj.instant();
        LocalDateTime ahoraLocal = TiempoNegocio.aLocal(ahora, zona);
        LocalDate hoy = ahoraLocal.toLocalDate();
        int diaIso = hoy.getDayOfWeek().getValue();

        List<Intervalo> negocioHoy = horarioNegocioRepository
                .findByNegocioIdOrderByDiaSemanaAscHoraInicioAscIdAsc(negocioId).stream()
                .filter(h -> h.getDiaSemana() == diaIso)
                .map(h -> intervalo(hoy, h.getHoraInicio(), h.getHoraFin()))
                .filter(i -> i != null)
                .toList();
        List<Bloqueo> bloqueos = bloqueoRepository.findByNegocioIdConBarbero(negocioId);
        // Un bloqueo sin barbero (p. ej. feriado) cierra el negocio completo en ese rango.
        boolean bloqueoNegocioActivo = bloqueos.stream()
                .anyMatch(b -> b.getBarbero() == null
                        && !b.getInicio().isAfter(ahora)
                        && b.getFin().isAfter(ahora));
        boolean abierto = !bloqueoNegocioActivo
                && negocioHoy.stream().anyMatch(i -> contiene(i, ahoraLocal));

        Map<Long, List<HorarioBarbero>> horariosPorBarbero = new HashMap<>();
        for (HorarioBarbero horario : horarioBarberoRepository
                .findByNegocioIdOrderByBarberoIdAscDiaSemanaAscHoraInicioAscIdAsc(negocioId)) {
            if (horario.getBarbero() != null) {
                horariosPorBarbero
                        .computeIfAbsent(horario.getBarbero().getId(), k -> new ArrayList<>())
                        .add(horario);
            }
        }

        Instant desde = TiempoNegocio.aUtc(hoy.atStartOfDay(), zona);
        Instant hasta = TiempoNegocio.aUtc(hoy.plusDays(1).atStartOfDay(), zona);
        List<Cita> citasHoy = citaRepository.delDia(negocioId, desde, hasta);

        List<AgendaEnVivoResponse.BarberoEnVivoDto> barberos = new ArrayList<>();
        for (Barbero barbero : barberoRepository
                .findByNegocioIdAndActivoTrueOrderByOrdenAscNombreAscIdAsc(negocioId)) {
            barberos.add(calcularBarbero(
                    barbero,
                    hoy,
                    diaIso,
                    ahora,
                    ahoraLocal,
                    zona,
                    abierto,
                    negocioHoy,
                    horariosPorBarbero.getOrDefault(barbero.getId(), List.of()),
                    bloqueos,
                    citasHoy));
        }

        return new AgendaEnVivoResponse(
                hoy.toString(),
                ahoraLocal.format(FORMATO_HORA),
                abierto,
                negocio.isAgendaPublicaActiva(),
                barberos);
    }

    private AgendaEnVivoResponse.BarberoEnVivoDto calcularBarbero(
            Barbero barbero,
            LocalDate hoy,
            int diaIso,
            Instant ahora,
            LocalDateTime ahoraLocal,
            ZoneId zona,
            boolean abierto,
            List<Intervalo> negocioHoy,
            List<HorarioBarbero> horariosBarbero,
            List<Bloqueo> bloqueos,
            List<Cita> citasHoy) {

        boolean enJornada = interseccion(negocioHoy, horariosBarbero, hoy, diaIso).stream()
                .anyMatch(i -> contiene(i, ahoraLocal));

        List<Cita> citasBarbero = citasHoy.stream()
                .filter(c -> c.getBarbero() != null && c.getBarbero().getId().equals(barbero.getId()))
                .filter(c -> ESTADOS_VISIBLES.contains(c.getEstado()))
                .sorted(Comparator.comparing(Cita::getInicio).thenComparing(Cita::getId))
                .toList();

        Optional<Cita> enAtencion = citasBarbero.stream()
                .filter(c -> c.getEstado() == EstadoCita.EN_ATENCION)
                .findFirst();
        Optional<Cita> citaEnCurso = citasBarbero.stream()
                .filter(c -> c.getEstado() == EstadoCita.CONFIRMADA)
                .filter(c -> {
                    LocalDateTime inicio = TiempoNegocio.aLocal(c.getInicio(), zona);
                    LocalDateTime fin = TiempoNegocio.aLocal(c.getFin(), zona);
                    return !inicio.isAfter(ahoraLocal) && ahoraLocal.isBefore(fin);
                })
                .findFirst();
        Optional<Cita> proxima = citasBarbero.stream()
                .filter(c -> TiempoNegocio.aLocal(c.getInicio(), zona).isAfter(ahoraLocal))
                .findFirst();

        Bloqueo bloqueoActual = bloqueos.stream()
                .filter(b -> b.getBarbero() == null || b.getBarbero().getId().equals(barbero.getId()))
                .filter(b -> !b.getInicio().isAfter(ahora) && b.getFin().isAfter(ahora))
                .max(Comparator.comparing(Bloqueo::getFin))
                .orElse(null);

        String estado;
        boolean disponibleAhora = false;
        String ocupadoHasta = null;
        Integer progreso = null;

        if (enAtencion.isPresent()) {
            Cita cita = enAtencion.get();
            estado = "EN_ATENCION";
            ocupadoHasta = formatoHora(cita.getFin(), zona);
            progreso = calcularProgreso(cita, ahoraLocal, zona);
        } else if (citaEnCurso.isPresent()) {
            Cita cita = citaEnCurso.get();
            estado = "OCUPADO";
            ocupadoHasta = formatoHora(cita.getFin(), zona);
            progreso = calcularProgreso(cita, ahoraLocal, zona);
        } else if (!abierto || !enJornada) {
            estado = "FUERA_DE_HORARIO";
        } else if (bloqueoActual != null) {
            estado = "BLOQUEADO";
            ocupadoHasta = formatoHora(bloqueoActual.getFin(), zona);
        } else {
            estado = "LIBRE";
            disponibleAhora = true;
        }

        String proximaCita = proxima
                .map(c -> formatoHora(c.getInicio(), zona))
                .orElse(null);

        return new AgendaEnVivoResponse.BarberoEnVivoDto(
                barbero.getId(),
                barbero.getNombre(),
                estado,
                disponibleAhora,
                ocupadoHasta,
                proximaCita,
                progreso);
    }

    private static List<Intervalo> interseccion(
            List<Intervalo> negocioHoy,
            List<HorarioBarbero> horariosBarbero,
            LocalDate hoy,
            int diaIso) {
        List<Intervalo> resultado = new ArrayList<>();
        for (HorarioBarbero horario : horariosBarbero) {
            if (horario.getDiaSemana() != diaIso) {
                continue;
            }
            Intervalo barbero = intervalo(hoy, horario.getHoraInicio(), horario.getHoraFin());
            if (barbero == null) {
                continue;
            }
            for (Intervalo negocio : negocioHoy) {
                LocalDateTime inicio = negocio.inicio().isAfter(barbero.inicio())
                        ? negocio.inicio()
                        : barbero.inicio();
                LocalDateTime fin = negocio.fin().isBefore(barbero.fin())
                        ? negocio.fin()
                        : barbero.fin();
                if (inicio.isBefore(fin)) {
                    resultado.add(new Intervalo(inicio, fin));
                }
            }
        }
        return resultado;
    }

    private static Intervalo intervalo(LocalDate fecha, LocalTime inicio, LocalTime fin) {
        if (inicio == null || fin == null) {
            return null;
        }
        LocalDateTime inicioLocal = fecha.atTime(inicio);
        LocalDateTime finLocal = fecha.atTime(fin);
        return inicioLocal.isBefore(finLocal) ? new Intervalo(inicioLocal, finLocal) : null;
    }

    private static boolean contiene(Intervalo intervalo, LocalDateTime hora) {
        return !hora.isBefore(intervalo.inicio()) && hora.isBefore(intervalo.fin());
    }

    private static String formatoHora(Instant instante, ZoneId zona) {
        return TiempoNegocio.aLocal(instante, zona).format(FORMATO_HORA);
    }

    private static Integer calcularProgreso(Cita cita, LocalDateTime ahoraLocal, ZoneId zona) {
        LocalDateTime inicio = TiempoNegocio.aLocal(cita.getInicio(), zona);
        LocalDateTime fin = TiempoNegocio.aLocal(cita.getFin(), zona);
        long totalSegundos = Duration.between(inicio, fin).getSeconds();
        if (totalSegundos <= 0) {
            return 0;
        }
        long transcurridos = Duration.between(inicio, ahoraLocal).getSeconds();
        long porcentaje = Math.round(100.0 * transcurridos / totalSegundos);
        return (int) Math.max(0, Math.min(100, porcentaje));
    }

    private record Intervalo(LocalDateTime inicio, LocalDateTime fin) {
    }
}
