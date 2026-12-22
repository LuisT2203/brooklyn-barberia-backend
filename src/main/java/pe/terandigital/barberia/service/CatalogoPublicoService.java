package pe.terandigital.barberia.service;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.terandigital.barberia.model.HorarioNegocio;
import pe.terandigital.barberia.repository.HorarioNegocioRepository;
import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.repository.BarberoRepository;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.exception.NegocioNoEncontradoException;
import pe.terandigital.barberia.repository.NegocioRepository;
import pe.terandigital.barberia.dto.CatalogoPublicoResponse.BarberoCatalogoDto;
import pe.terandigital.barberia.dto.CatalogoPublicoResponse.FidelidadCatalogoDto;
import pe.terandigital.barberia.dto.CatalogoPublicoResponse.NegocioCatalogoDto;
import pe.terandigital.barberia.dto.CatalogoPublicoResponse.ServicioCatalogoDto;
import pe.terandigital.barberia.dto.CatalogoPublicoResponse.TramoHorarioPublicoDto;
import pe.terandigital.barberia.model.Servicio;
import pe.terandigital.barberia.repository.ServicioRepository;

import pe.terandigital.barberia.dto.CatalogoPublicoResponse;
/**
 * Arma el catálogo público de un negocio por slug: solo servicios activos, barberos activos,
 * las relaciones entre ellos que estén vigentes, los ajustes públicos de agenda y el horario
 * semanal del negocio.
 */
@Service
public class CatalogoPublicoService {

    private static final DateTimeFormatter FORMATO_HORA = DateTimeFormatter.ofPattern("HH:mm");

    private final NegocioRepository negocioRepository;
    private final ServicioRepository servicioRepository;
    private final BarberoRepository barberoRepository;
    private final HorarioNegocioRepository horarioNegocioRepository;
    private final FidelidadService fidelidadService;

    public CatalogoPublicoService(
            NegocioRepository negocioRepository,
            ServicioRepository servicioRepository,
            BarberoRepository barberoRepository,
            HorarioNegocioRepository horarioNegocioRepository,
            FidelidadService fidelidadService) {
        this.negocioRepository = negocioRepository;
        this.servicioRepository = servicioRepository;
        this.barberoRepository = barberoRepository;
        this.horarioNegocioRepository = horarioNegocioRepository;
        this.fidelidadService = fidelidadService;
    }

    @Transactional(readOnly = true)
    public CatalogoPublicoResponse catalogo(String slug) {
        Negocio negocio = negocioRepository.findBySlug(slug)
                .orElseThrow(NegocioNoEncontradoException::new);
        Long negocioId = negocio.getId();

        List<Barbero> barberosActivos =
                barberoRepository.findByNegocioIdAndActivoTrueOrderByOrdenAscNombreAscIdAsc(negocioId);
        Set<Long> idsBarberosActivos = new HashSet<>();
        for (Barbero barbero : barberosActivos) {
            idsBarberosActivos.add(barbero.getId());
        }

        List<Servicio> serviciosActivos = servicioRepository.findByNegocioIdConBarberos(negocioId).stream()
                .filter(Servicio::isActivo)
                .toList();
        Set<Long> idsServiciosActivos = new HashSet<>();
        for (Servicio servicio : serviciosActivos) {
            idsServiciosActivos.add(servicio.getId());
        }

        List<ServicioCatalogoDto> serviciosDto = new ArrayList<>(serviciosActivos.size());
        for (Servicio servicio : serviciosActivos) {
            List<Long> barberosIds = servicio.getBarberos().stream()
                    .map(Barbero::getId)
                    .filter(idsBarberosActivos::contains)
                    .sorted()
                    .toList();
            serviciosDto.add(new ServicioCatalogoDto(
                    servicio.getId(),
                    servicio.getNombre(),
                    servicio.getDescripcion(),
                    servicio.getPrecio(),
                    servicio.getDuracionMin(),
                    servicio.getCategoria(),
                    servicio.getImagenUrl(),
                    servicio.getOrden(),
                    barberosIds));
        }

        List<BarberoCatalogoDto> barberosDto = new ArrayList<>(barberosActivos.size());
        for (Barbero barbero : barberosActivos) {
            List<Long> serviciosIds = serviciosActivos.stream()
                    .filter(servicio -> servicio.getBarberos().stream()
                            .anyMatch(b -> b.getId().equals(barbero.getId())))
                    .map(Servicio::getId)
                    .toList();
            barberosDto.add(new BarberoCatalogoDto(
                    barbero.getId(),
                    barbero.getNombre(),
                    barbero.getFotoUrl(),
                    barbero.getOrden(),
                    serviciosIds));
        }
        // Orden estable por si los servicios cambian de orden en el futuro.
        serviciosDto.sort(Comparator.comparingInt(ServicioCatalogoDto::orden)
                .thenComparing(ServicioCatalogoDto::nombre));

        List<TramoHorarioPublicoDto> horario = horarioNegocioRepository
                .findByNegocioIdOrderByDiaSemanaAscHoraInicioAscIdAsc(negocioId).stream()
                .map(CatalogoPublicoService::tramoDto)
                .toList();

        FidelidadService.ConfiguracionVigente fidelidad = fidelidadService.configuracionVigente(negocioId);
        FidelidadCatalogoDto fidelidadDto = new FidelidadCatalogoDto(
                fidelidad.activa(),
                fidelidad.nombre(),
                fidelidad.sellosRequeridos(),
                fidelidad.premio());

        return new CatalogoPublicoResponse(
                NegocioCatalogoDto.desde(negocio, horario),
                serviciosDto,
                barberosDto,
                fidelidadDto);
    }

    private static TramoHorarioPublicoDto tramoDto(HorarioNegocio tramo) {
        return new TramoHorarioPublicoDto(
                tramo.getDiaSemana(),
                FORMATO_HORA.format(tramo.getHoraInicio()),
                FORMATO_HORA.format(tramo.getHoraFin()));
    }
}
