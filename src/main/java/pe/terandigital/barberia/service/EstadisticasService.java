package pe.terandigital.barberia.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.terandigital.barberia.dto.EstadisticasResponse;
import pe.terandigital.barberia.exception.SolicitudInvalidaException;
import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.model.EstadoCita;
import pe.terandigital.barberia.model.EventoSello;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.model.OrigenCita;
import pe.terandigital.barberia.model.Usuario;
import pe.terandigital.barberia.repository.CitaRepository;
import pe.terandigital.barberia.repository.EventoSelloRepository;
import pe.terandigital.barberia.security.UsuarioPrincipal;
import pe.terandigital.barberia.util.TiempoNegocio;

/**
 * Estadísticas del dueño calculadas sobre las citas y eventos de fidelidad ya registrados.
 *
 * <p>Decisiones:
 * <ul>
 *   <li>El rango [desde, hasta] es de fechas locales del negocio (por defecto, el mes en curso
 *       hasta hoy). Se convierte a UTC para consultar {@code cita.inicio} y
 *       {@code evento_sello.creado_en}, y se agrupa por fecha/hora local.</li>
 *   <li>Los ingresos son la suma del precio snapshot de las citas COMPLETADA del rango; es
 *       facturación bruta estimada (sin visitas sin cita, descuentos, propinas ni medios de pago).</li>
 *   <li>Un cliente es "nuevo" si su primera cita COMPLETADA de todos los tiempos cae dentro del
 *       rango; si ya tenía una anterior, es "recurrente".</li>
 * </ul>
 */
@Service
public class EstadisticasService {

    public static final int MAX_DIAS_RANGO = 366;

    private static final String[] ETIQUETAS_DIA = {"LUN", "MAR", "MIE", "JUE", "VIE", "SAB", "DOM"};

    private final UsuarioActualService usuarioActual;
    private final CitaRepository citaRepository;
    private final EventoSelloRepository eventoRepository;
    private final Clock clock;

    public EstadisticasService(
            UsuarioActualService usuarioActual,
            CitaRepository citaRepository,
            EventoSelloRepository eventoRepository,
            Clock clock) {
        this.usuarioActual = usuarioActual;
        this.citaRepository = citaRepository;
        this.eventoRepository = eventoRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public EstadisticasResponse obtener(
            UsuarioPrincipal principal, LocalDate desdeSolicitado, LocalDate hastaSolicitado) {
        Usuario usuario = usuarioActual.cargarActivo(principal);
        Negocio negocio = usuario.getNegocio();
        ZoneId zona = TiempoNegocio.zona(negocio.getZonaHoraria());
        LocalDate hoy = LocalDate.now(clock.withZone(zona));
        Rango rango = normalizarRango(desdeSolicitado, hastaSolicitado, hoy);

        Instant desdeUtc = rango.desde().atStartOfDay(zona).toInstant();
        Instant hastaUtc = rango.hasta().plusDays(1).atStartOfDay(zona).toInstant();

        List<Cita> citas = citaRepository.delRango(negocio.getId(), desdeUtc, hastaUtc);
        List<EventoSello> eventos = eventoRepository.delRango(negocio.getId(), desdeUtc, hastaUtc);

        Map<LocalDate, AcumuladoDia> dias = new LinkedHashMap<>();
        for (LocalDate fecha = rango.desde(); !fecha.isAfter(rango.hasta()); fecha = fecha.plusDays(1)) {
            dias.put(fecha, new AcumuladoDia());
        }
        Map<EstadoCita, Long> porEstado = new EnumMap<>(EstadoCita.class);
        for (EstadoCita estado : EstadoCita.values()) {
            porEstado.put(estado, 0L);
        }
        Map<OrigenCita, Long> porOrigen = new EnumMap<>(OrigenCita.class);
        for (OrigenCita origen : OrigenCita.values()) {
            porOrigen.put(origen, 0L);
        }
        long[] porDiaSemana = new long[7];
        Map<Integer, Long> porHora = new TreeMap<>();
        Map<String, AcumuladoServicio> servicios = new HashMap<>();
        Map<Long, AcumuladoBarbero> barberos = new LinkedHashMap<>();
        Map<Long, AcumuladoCliente> clientes = new HashMap<>();
        Set<Long> clientesAtendidos = new HashSet<>();

        BigDecimal ingresosTotales = BigDecimal.ZERO;
        long completadasTotales = 0;

        for (Cita cita : citas) {
            LocalDateTime inicioLocal = LocalDateTime.ofInstant(cita.getInicio(), zona);
            LocalDate fecha = inicioLocal.toLocalDate();

            AcumuladoDia dia = dias.get(fecha);
            if (dia != null) {
                dia.citas++;
            }
            porEstado.merge(cita.getEstado(), 1L, Long::sum);
            porOrigen.merge(cita.getOrigen(), 1L, Long::sum);
            porDiaSemana[inicioLocal.getDayOfWeek().getValue() - 1]++;
            porHora.merge(inicioLocal.getHour(), 1L, Long::sum);

            AcumuladoBarbero barbero = barberos.computeIfAbsent(
                    cita.getBarbero().getId(),
                    id -> new AcumuladoBarbero(id, cita.getBarbero().getNombre()));
            barbero.citasTotales++;
            if (cita.getEstado() == EstadoCita.CANCELADA) {
                barbero.canceladas++;
            } else if (cita.getEstado() == EstadoCita.NO_ASISTIO) {
                barbero.noAsistio++;
            }

            if (cita.getEstado() == EstadoCita.COMPLETADA) {
                BigDecimal precio = cita.getPrecio() == null ? BigDecimal.ZERO : cita.getPrecio();
                ingresosTotales = ingresosTotales.add(precio);
                completadasTotales++;
                if (dia != null) {
                    dia.completadas++;
                    dia.ingresos = dia.ingresos.add(precio);
                }
                barbero.completadas++;
                barbero.ingresos = barbero.ingresos.add(precio);

                String nombreServicio = cita.getServicioNombre() == null ? "Sin servicio" : cita.getServicioNombre();
                AcumuladoServicio servicio = servicios.computeIfAbsent(
                        nombreServicio, nombre -> new AcumuladoServicio(nombreServicio));
                servicio.completadas++;
                servicio.ingresos = servicio.ingresos.add(precio);

                Long clienteId = cita.getCliente().getId();
                clientesAtendidos.add(clienteId);
                AcumuladoCliente cliente = clientes.computeIfAbsent(
                        clienteId, id -> new AcumuladoCliente(id, cita.getCliente().getNombre()));
                cliente.nombre = cita.getCliente().getNombre();
                cliente.completadas++;
                cliente.ingresos = cliente.ingresos.add(precio);
            }
        }

        long clientesNuevos = 0;
        long clientesRecurrentes = 0;
        if (!clientesAtendidos.isEmpty()) {
            for (Object[] fila : citaRepository.primeraCitaCompletadaPorClientes(
                    negocio.getId(), EstadoCita.COMPLETADA, clientesAtendidos)) {
                Instant primera = (Instant) fila[1];
                if (primera != null && !primera.isBefore(desdeUtc)) {
                    clientesNuevos++;
                } else {
                    clientesRecurrentes++;
                }
            }
        }

        long sellosOtorgados = 0;
        long sellosDescontados = 0;
        long visitasRegistradas = 0;
        long premiosCanjeados = 0;
        for (EventoSello evento : eventos) {
            int delta = evento.getDelta();
            if (delta > 0) {
                sellosOtorgados += delta;
            } else {
                sellosDescontados += Math.abs((long) delta);
            }
            if (evento.getTipo() == pe.terandigital.barberia.model.TipoEventoSello.VISITA_LOCAL) {
                visitasRegistradas++;
            } else if (evento.getTipo() == pe.terandigital.barberia.model.TipoEventoSello.CANJE) {
                premiosCanjeados++;
            }
        }

        long totalCitas = citas.size();
        long canceladas = porEstado.getOrDefault(EstadoCita.CANCELADA, 0L);
        long noAsistio = porEstado.getOrDefault(EstadoCita.NO_ASISTIO, 0L);
        long publicas = porOrigen.getOrDefault(OrigenCita.PUBLICA, 0L);
        long manuales = porOrigen.getOrDefault(OrigenCita.ADMIN, 0L);

        EstadisticasResponse.Resumen resumen = new EstadisticasResponse.Resumen(
                money(ingresosTotales),
                completadasTotales,
                promedio(ingresosTotales, completadasTotales),
                totalCitas,
                canceladas,
                noAsistio,
                clientesAtendidos.size(),
                clientesNuevos,
                clientesRecurrentes,
                publicas,
                manuales);

        List<EstadisticasResponse.Dia> serieDiaria = new ArrayList<>(dias.size());
        for (Map.Entry<LocalDate, AcumuladoDia> entrada : dias.entrySet()) {
            AcumuladoDia acumulado = entrada.getValue();
            serieDiaria.add(new EstadisticasResponse.Dia(
                    entrada.getKey(),
                    acumulado.citas,
                    acumulado.completadas,
                    money(acumulado.ingresos)));
        }

        Comparator<AcumuladoServicio> ordenServicios = Comparator
                .comparing((AcumuladoServicio s) -> s.ingresos, Comparator.reverseOrder())
                .thenComparing(Comparator.comparingLong((AcumuladoServicio s) -> s.completadas).reversed())
                .thenComparing(s -> s.nombre);
        List<EstadisticasResponse.Servicio> porServicio = servicios.values().stream()
                .sorted(ordenServicios)
                .map(s -> new EstadisticasResponse.Servicio(s.nombre, s.completadas, money(s.ingresos)))
                .toList();

        Comparator<AcumuladoBarbero> ordenBarberos = Comparator
                .comparing((AcumuladoBarbero b) -> b.ingresos, Comparator.reverseOrder())
                .thenComparing(Comparator.comparingLong((AcumuladoBarbero b) -> b.completadas).reversed())
                .thenComparing(b -> b.nombre);
        List<EstadisticasResponse.Barbero> porBarbero = barberos.values().stream()
                .sorted(ordenBarberos)
                .map(b -> new EstadisticasResponse.Barbero(
                        b.id,
                        b.nombre,
                        b.citasTotales,
                        b.completadas,
                        b.canceladas,
                        b.noAsistio,
                        money(b.ingresos),
                        promedio(b.ingresos, b.completadas)))
                .toList();

        List<EstadisticasResponse.Estado> estados = new ArrayList<>();
        for (EstadoCita estado : EstadoCita.values()) {
            estados.add(new EstadisticasResponse.Estado(estado, porEstado.getOrDefault(estado, 0L)));
        }

        List<EstadisticasResponse.Origen> origenes = new ArrayList<>();
        for (OrigenCita origen : OrigenCita.values()) {
            origenes.add(new EstadisticasResponse.Origen(origen, porOrigen.getOrDefault(origen, 0L)));
        }

        List<EstadisticasResponse.DiaSemana> diasSemana = new ArrayList<>(7);
        for (int indice = 0; indice < ETIQUETAS_DIA.length; indice++) {
            diasSemana.add(new EstadisticasResponse.DiaSemana(ETIQUETAS_DIA[indice], porDiaSemana[indice]));
        }

        List<EstadisticasResponse.Hora> horas = new ArrayList<>();
        for (Map.Entry<Integer, Long> entrada : porHora.entrySet()) {
            horas.add(new EstadisticasResponse.Hora(
                    String.format("%02d:00", entrada.getKey()), entrada.getValue()));
        }

        Comparator<AcumuladoCliente> ordenClientes = Comparator
                .comparingLong((AcumuladoCliente c) -> c.completadas).reversed()
                .thenComparing((AcumuladoCliente c) -> c.ingresos, Comparator.reverseOrder())
                .thenComparing(c -> c.nombre);
        List<EstadisticasResponse.Cliente> topClientes = clientes.values().stream()
                .sorted(ordenClientes)
                .limit(5)
                .map(c -> new EstadisticasResponse.Cliente(c.id, c.nombre, c.completadas, money(c.ingresos)))
                .toList();

        return new EstadisticasResponse(
                rango.desde(),
                rango.hasta(),
                zona.getId(),
                negocio.getMoneda(),
                Instant.now(clock),
                resumen,
                new EstadisticasResponse.Fidelidad(
                        sellosOtorgados, sellosDescontados, visitasRegistradas, premiosCanjeados),
                serieDiaria,
                porServicio,
                porBarbero,
                estados,
                origenes,
                diasSemana,
                horas,
                topClientes);
    }

    private static Rango normalizarRango(LocalDate desde, LocalDate hasta, LocalDate hoy) {
        if (desde == null && hasta == null) {
            return new Rango(hoy.withDayOfMonth(1), hoy);
        }
        if (desde == null || hasta == null) {
            throw new SolicitudInvalidaException("Debes indicar desde y hasta juntos");
        }
        if (desde.isAfter(hasta)) {
            throw new SolicitudInvalidaException("La fecha desde no puede ser posterior a la fecha hasta");
        }
        long dias = java.time.temporal.ChronoUnit.DAYS.between(desde, hasta) + 1;
        if (dias > MAX_DIAS_RANGO) {
            throw new SolicitudInvalidaException("El rango de fechas no puede superar 366 días");
        }
        return new Rango(desde, hasta);
    }

    private static BigDecimal money(BigDecimal valor) {
        return (valor == null ? BigDecimal.ZERO : valor).setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal promedio(BigDecimal total, long cantidad) {
        if (cantidad <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return total.divide(BigDecimal.valueOf(cantidad), 2, RoundingMode.HALF_UP);
    }

    private record Rango(LocalDate desde, LocalDate hasta) {
    }

    private static final class AcumuladoDia {
        private long citas;
        private long completadas;
        private BigDecimal ingresos = BigDecimal.ZERO;
    }

    private static final class AcumuladoServicio {
        private final String nombre;
        private long completadas;
        private BigDecimal ingresos = BigDecimal.ZERO;

        private AcumuladoServicio(String nombre) {
            this.nombre = nombre;
        }
    }

    private static final class AcumuladoBarbero {
        private final Long id;
        private final String nombre;
        private long citasTotales;
        private long completadas;
        private long canceladas;
        private long noAsistio;
        private BigDecimal ingresos = BigDecimal.ZERO;

        private AcumuladoBarbero(Long id, String nombre) {
            this.id = id;
            this.nombre = nombre;
        }
    }

    private static final class AcumuladoCliente {
        private final Long id;
        private String nombre;
        private long completadas;
        private BigDecimal ingresos = BigDecimal.ZERO;

        private AcumuladoCliente(Long id, String nombre) {
            this.id = id;
            this.nombre = nombre;
        }
    }
}
