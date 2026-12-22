package pe.terandigital.barberia.util;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

import pe.terandigital.barberia.model.Bloqueo;
/**
 * Cálculo puro de horarios disponibles para un barbero, un servicio y una fecha (RN-02).
 * No depende de Spring ni lee relojes internos: {@code ahora} y todos los datos llegan como
 * parámetros en hora local del negocio ({@code America/Lima}). Los bloqueos también llegan
 * convertidos a hora local; los intervalos ocupados (citas activas) son rangos inicio/fin.
 *
 * <p>Reglas:
 * <ul>
 *   <li>Fecha anterior a hoy o posterior a hoy + horizonte (el día límite inclusive) → vacío.</li>
 *   <li>Sin tramos de negocio o sin tramos del barbero para ese día → vacío.</li>
 *   <li>Se cruzan los tramos del negocio con los del barbero (intersección).</li>
 *   <li>Se restan los bloqueos que aplican: los del negocio ({@code barberoId} null) y los del
 *       propio barbero; los de otros barberos no afectan.</li>
 *   <li>Los candidatos se alinean a múltiplos de {@code granularidadMin} desde las 00:00.</li>
 *   <li>El candidato debe empezar dentro del intervalo libre y {@code candidato + duracionMin}
 *       debe terminar dentro (≤ fin).</li>
 *   <li>Se descartan los candidatos que se superponen con un intervalo ocupado (tocar borde
 *       está permitido) y los anteriores a {@code ahora + antelacionMinimaMin}.</li>
 * </ul>
 *
 * <p>Devuelve los inicios ordenados de menor a mayor.
 */
public final class CalculadoraDisponibilidad {

    /** Tramo semanal: {@code diaSemana} ISO (1 = lunes ... 7 = domingo). */
    public record Tramo(int diaSemana, LocalTime horaInicio, LocalTime horaFin) {
    }

    /** Bloqueo en hora local del negocio. {@code barberoId} null = todo el negocio. */
    public record Bloqueo(LocalDateTime inicio, LocalDateTime fin, Long barberoId) {

        public static Bloqueo deNegocio(LocalDateTime inicio, LocalDateTime fin) {
            return new Bloqueo(inicio, fin, null);
        }

        public static Bloqueo deBarbero(long barberoId, LocalDateTime inicio, LocalDateTime fin) {
            return new Bloqueo(inicio, fin, barberoId);
        }
    }

    /** Intervalo ocupado (cita activa) en hora local del negocio. */
    public record Intervalo(LocalDateTime inicio, LocalDateTime fin) {
    }

    /** Datos completos para calcular la disponibilidad de un barbero en una fecha. */
    public record Datos(
            LocalDate fecha,
            LocalDateTime ahora,
            int granularidadMin,
            int antelacionMinimaMin,
            int horizonteDias,
            int duracionMin,
            long barberoId,
            List<Tramo> horarioNegocio,
            List<Tramo> horarioBarbero,
            List<Bloqueo> bloqueos,
            List<Intervalo> ocupados) {
    }

    private CalculadoraDisponibilidad() {
    }

    public static List<LocalDateTime> calcular(Datos datos) {
        if (datos == null || datos.fecha() == null || datos.ahora() == null) {
            throw new IllegalArgumentException("La fecha y el ahora son obligatorios");
        }
        if (datos.granularidadMin() <= 0) {
            throw new IllegalArgumentException("La granularidad debe ser mayor que 0");
        }
        if (datos.duracionMin() <= 0) {
            throw new IllegalArgumentException("La duración debe ser mayor que 0");
        }

        LocalDate fecha = datos.fecha();
        LocalDate hoy = datos.ahora().toLocalDate();

        // 1) Rango de fechas permitido: [hoy, hoy + horizonte], ambos inclusive.
        if (fecha.isBefore(hoy)) {
            return List.of();
        }
        if (fecha.isAfter(hoy.plusDays(datos.horizonteDias()))) {
            return List.of();
        }

        // 2) Tramos del día (ISO: 1 = lunes ... 7 = domingo).
        int diaIso = fecha.getDayOfWeek().getValue();
        List<Intervalo> tramosNegocio = intervalosDelDia(datos.horarioNegocio(), fecha, diaIso);
        List<Intervalo> tramosBarbero = intervalosDelDia(datos.horarioBarbero(), fecha, diaIso);
        if (tramosNegocio.isEmpty() || tramosBarbero.isEmpty()) {
            return List.of();
        }

        // 3) Intersección negocio ∩ barbero.
        List<Intervalo> libres = new ArrayList<>();
        for (Intervalo negocio : tramosNegocio) {
            for (Intervalo barbero : tramosBarbero) {
                LocalDateTime inicio = max(negocio.inicio(), barbero.inicio());
                LocalDateTime fin = min(negocio.fin(), barbero.fin());
                if (inicio.isBefore(fin)) {
                    libres.add(new Intervalo(inicio, fin));
                }
            }
        }

        // 4) Restar bloqueos del negocio (barberoId null) y del propio barbero.
        List<Intervalo> bloqueosAplicables = new ArrayList<>();
        if (datos.bloqueos() != null) {
            for (Bloqueo bloqueo : datos.bloqueos()) {
                if (bloqueo == null || bloqueo.inicio() == null || bloqueo.fin() == null) {
                    continue;
                }
                boolean esDelNegocio = bloqueo.barberoId() == null;
                boolean esDeEsteBarbero = bloqueo.barberoId() != null
                        && bloqueo.barberoId() == datos.barberoId();
                if (esDelNegocio || esDeEsteBarbero) {
                    bloqueosAplicables.add(new Intervalo(bloqueo.inicio(), bloqueo.fin()));
                }
            }
        }
        libres = restar(libres, bloqueosAplicables);
        if (libres.isEmpty()) {
            return List.of();
        }

        // 5) Generar candidatos alineados a la granularidad y aplicar duración, antelación y ocupados.
        LocalDateTime minimo = datos.ahora().plusMinutes(datos.antelacionMinimaMin());
        List<Intervalo> ocupados = datos.ocupados() == null ? List.of() : datos.ocupados();
        int granularidad = datos.granularidadMin();
        int duracion = datos.duracionMin();
        LocalDateTime medianoche = fecha.atStartOfDay();

        TreeSet<LocalDateTime> resultado = new TreeSet<>();
        for (Intervalo libre : libres) {
            long minutosDesdeInicio = Duration.between(medianoche, libre.inicio()).toMinutes();
            long resto = Math.floorMod(minutosDesdeInicio, granularidad);
            long primerMinuto = resto == 0 ? minutosDesdeInicio : minutosDesdeInicio + (granularidad - resto);

            for (long minuto = primerMinuto; ; minuto += granularidad) {
                LocalDateTime candidato = medianoche.plusMinutes(minuto);
                LocalDateTime candidatoFin = candidato.plusMinutes(duracion);
                if (candidatoFin.isAfter(libre.fin())) {
                    break;
                }
                if (candidato.isBefore(libre.inicio())) {
                    continue;
                }
                if (candidato.isBefore(minimo)) {
                    continue;
                }
                if (seSuperponeConOcupado(candidato, candidatoFin, ocupados)) {
                    continue;
                }
                resultado.add(candidato);
            }
        }
        return new ArrayList<>(resultado);
    }

    private static List<Intervalo> intervalosDelDia(List<Tramo> tramos, LocalDate fecha, int diaIso) {
        if (tramos == null || tramos.isEmpty()) {
            return List.of();
        }
        List<Intervalo> resultado = new ArrayList<>();
        for (Tramo tramo : tramos) {
            if (tramo == null || tramo.horaInicio() == null || tramo.horaFin() == null) {
                continue;
            }
            if (tramo.diaSemana() != diaIso) {
                continue;
            }
            LocalDateTime inicio = fecha.atTime(tramo.horaInicio());
            LocalDateTime fin = fecha.atTime(tramo.horaFin());
            if (inicio.isBefore(fin)) {
                resultado.add(new Intervalo(inicio, fin));
            }
        }
        return resultado;
    }

    private static List<Intervalo> restar(List<Intervalo> base, List<Intervalo> restas) {
        List<Intervalo> actuales = new ArrayList<>(base);
        for (Intervalo resta : restas) {
            if (resta == null || resta.inicio() == null || resta.fin() == null
                    || !resta.inicio().isBefore(resta.fin())) {
                continue;
            }
            List<Intervalo> siguientes = new ArrayList<>();
            for (Intervalo actual : actuales) {
                boolean seCruzan = resta.inicio().isBefore(actual.fin())
                        && resta.fin().isAfter(actual.inicio());
                if (!seCruzan) {
                    siguientes.add(actual);
                    continue;
                }
                if (actual.inicio().isBefore(resta.inicio())) {
                    siguientes.add(new Intervalo(actual.inicio(), resta.inicio()));
                }
                if (resta.fin().isBefore(actual.fin())) {
                    siguientes.add(new Intervalo(resta.fin(), actual.fin()));
                }
            }
            actuales = siguientes;
        }
        return actuales;
    }

    private static boolean seSuperponeConOcupado(
            LocalDateTime inicio, LocalDateTime fin, List<Intervalo> ocupados) {
        for (Intervalo ocupado : ocupados) {
            if (ocupado == null || ocupado.inicio() == null || ocupado.fin() == null) {
                continue;
            }
            // Tocar borde está permitido: fin de uno = inicio de otro no es choque.
            if (inicio.isBefore(ocupado.fin()) && fin.isAfter(ocupado.inicio())) {
                return true;
            }
        }
        return false;
    }

    private static LocalDateTime max(LocalDateTime a, LocalDateTime b) {
        return a.isAfter(b) ? a : b;
    }

    private static LocalDateTime min(LocalDateTime a, LocalDateTime b) {
        return a.isBefore(b) ? a : b;
    }
}
