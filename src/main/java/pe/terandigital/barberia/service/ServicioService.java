package pe.terandigital.barberia.service;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.terandigital.barberia.security.UsuarioPrincipal;
import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.repository.BarberoRepository;
import pe.terandigital.barberia.repository.CitaRepository;
import pe.terandigital.barberia.exception.ConflictoException;
import pe.terandigital.barberia.exception.RecursoNoEncontradoException;
import pe.terandigital.barberia.exception.SolicitudInvalidaException;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.repository.NegocioRepository;

import pe.terandigital.barberia.dto.ServicioRequest;
import pe.terandigital.barberia.dto.ServicioResponse;
import pe.terandigital.barberia.model.Servicio;
import pe.terandigital.barberia.repository.ServicioRepository;
/**
 * Gestión de servicios del negocio autenticado. El negocio siempre sale de la sesión.
 */
@Service
public class ServicioService {

    private final ServicioRepository servicioRepository;
    private final BarberoRepository barberoRepository;
    private final CitaRepository citaRepository;
    private final NegocioRepository negocioRepository;
    private final UsuarioActualService usuarioActual;

    public ServicioService(
            ServicioRepository servicioRepository,
            BarberoRepository barberoRepository,
            CitaRepository citaRepository,
            NegocioRepository negocioRepository,
            UsuarioActualService usuarioActual) {
        this.servicioRepository = servicioRepository;
        this.barberoRepository = barberoRepository;
        this.citaRepository = citaRepository;
        this.negocioRepository = negocioRepository;
        this.usuarioActual = usuarioActual;
    }

    @Transactional(readOnly = true)
    public List<ServicioResponse> listar(UsuarioPrincipal principal) {
        Long negocioId = usuarioActual.negocioIdActivo(principal);
        return servicioRepository.findByNegocioIdConBarberos(negocioId).stream()
                .map(ServicioResponse::desde)
                .toList();
    }

    @Transactional
    public ServicioResponse crear(UsuarioPrincipal principal, ServicioRequest solicitud) {
        Long negocioId = usuarioActual.negocioIdActivo(principal);
        Negocio negocio = negocioRepository.findById(negocioId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Negocio no encontrado"));

        verificarNombreDisponible(negocioId, solicitud.nombre(), null);

        Set<Barbero> barberos = resolverBarberos(negocioId, solicitud.barberosIds());
        Servicio servicio = new Servicio(
                negocio,
                solicitud.nombre(),
                solicitud.descripcion(),
                solicitud.precio(),
                solicitud.duracionMin(),
                solicitud.categoria(),
                solicitud.imagenUrl(),
                solicitud.activo(),
                solicitud.orden());
        servicio.getBarberos().addAll(barberos);

        Servicio guardado = guardarTraduciendoConflicto(servicio);
        return ServicioResponse.desde(guardado);
    }

    @Transactional
    public ServicioResponse actualizar(UsuarioPrincipal principal, Long id, ServicioRequest solicitud) {
        Long negocioId = usuarioActual.negocioIdActivo(principal);
        Servicio servicio = servicioRepository.findByIdAndNegocioId(id, negocioId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Servicio no encontrado"));

        verificarNombreDisponible(negocioId, solicitud.nombre(), id);

        // Si barberosIds viene nulo se conservan los vínculos actuales; si viene lista (aunque esté
        // vacía), se reemplazan por completo.
        Set<Barbero> barberos = solicitud.barberosIds() == null
                ? null
                : resolverBarberos(negocioId, solicitud.barberosIds());

        servicio.setNombre(solicitud.nombre());
        servicio.setDescripcion(solicitud.descripcion());
        servicio.setPrecio(solicitud.precio());
        servicio.setDuracionMin(solicitud.duracionMin());
        servicio.setCategoria(solicitud.categoria());
        servicio.setImagenUrl(solicitud.imagenUrl());
        servicio.setActivo(solicitud.activo());
        servicio.setOrden(solicitud.orden());
        if (barberos != null) {
            servicio.getBarberos().clear();
            servicio.getBarberos().addAll(barberos);
        }

        Servicio guardado = guardarTraduciendoConflicto(servicio);
        return ServicioResponse.desde(guardado);
    }

    @Transactional
    public void eliminar(UsuarioPrincipal principal, Long id) {
        Long negocioId = usuarioActual.negocioIdActivo(principal);
        Servicio servicio = servicioRepository.findByIdAndNegocioId(id, negocioId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Servicio no encontrado"));
        if (citaRepository.existsByServicioId(id)) {
            throw new ConflictoException("No se puede eliminar el servicio '" + servicio.getNombre()
                    + "' porque tiene citas asociadas. Desactívalo si ya no se ofrece.");
        }
        try {
            servicioRepository.delete(servicio);
            servicioRepository.flush();
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictoException("No se puede eliminar el servicio '" + servicio.getNombre()
                    + "' porque tiene citas asociadas. Desactívalo si ya no se ofrece.");
        }
    }

    private void verificarNombreDisponible(Long negocioId, String nombre, Long idActual) {
        servicioRepository.findByNegocioIdAndNombre(negocioId, nombre).ifPresent(existente -> {
            if (idActual == null || !existente.getId().equals(idActual)) {
                throw new ConflictoException("Ya existe un servicio con ese nombre en el negocio");
            }
        });
    }

    /**
     * Carga los barberos indicados verificando que existan y pertenezcan al mismo negocio.
     * Un id de otro negocio o inexistente responde 400 sin revelar cuál de las dos cosas.
     */
    private Set<Barbero> resolverBarberos(Long negocioId, List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return new LinkedHashSet<>();
        }
        List<Barbero> encontrados = barberoRepository.findByNegocioIdAndIdIn(negocioId, ids);
        if (encontrados.size() != ids.size()) {
            throw new SolicitudInvalidaException("Uno o más barberos no existen en este negocio");
        }
        return new LinkedHashSet<>(encontrados);
    }

    private Servicio guardarTraduciendoConflicto(Servicio servicio) {
        try {
            return servicioRepository.saveAndFlush(servicio);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictoException("Ya existe un servicio con ese nombre en el negocio");
        }
    }
}
