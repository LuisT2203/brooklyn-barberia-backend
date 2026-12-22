package pe.terandigital.barberia.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.terandigital.barberia.model.HorarioBarbero;
import pe.terandigital.barberia.repository.HorarioBarberoRepository;
import pe.terandigital.barberia.model.HorarioNegocio;
import pe.terandigital.barberia.repository.HorarioNegocioRepository;
import pe.terandigital.barberia.security.UsuarioPrincipal;
import pe.terandigital.barberia.repository.CitaRepository;
import pe.terandigital.barberia.exception.ConflictoException;
import pe.terandigital.barberia.exception.RecursoNoEncontradoException;
import pe.terandigital.barberia.exception.SolicitudInvalidaException;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.repository.NegocioRepository;
import pe.terandigital.barberia.dto.NegocioResponse;
import pe.terandigital.barberia.model.Servicio;
import pe.terandigital.barberia.repository.ServicioRepository;
import pe.terandigital.barberia.model.RolUsuario;
import pe.terandigital.barberia.model.Usuario;
import pe.terandigital.barberia.repository.UsuarioRepository;

import pe.terandigital.barberia.dto.AccesoBarberoRequest;
import pe.terandigital.barberia.dto.AccesoBarberoResponse;
import pe.terandigital.barberia.dto.BarberoPerfilResponse;
import pe.terandigital.barberia.dto.BarberoRequest;
import pe.terandigital.barberia.dto.BarberoResponse;
import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.repository.BarberoRepository;
/**
 * Gestión de barberos, sus servicios y su acceso al panel (dueño), más el perfil del barbero
 * autenticado. El negocio y el barbero salen siempre de la sesión, nunca de parámetros.
 */
@Service
public class BarberoService {

    private final BarberoRepository barberoRepository;
    private final ServicioRepository servicioRepository;
    private final NegocioRepository negocioRepository;
    private final UsuarioRepository usuarioRepository;
    private final HorarioNegocioRepository horarioNegocioRepository;
    private final HorarioBarberoRepository horarioBarberoRepository;
    private final CitaRepository citaRepository;
    private final PasswordEncoder passwordEncoder;
    private final UsuarioActualService usuarioActual;

    public BarberoService(
            BarberoRepository barberoRepository,
            ServicioRepository servicioRepository,
            NegocioRepository negocioRepository,
            UsuarioRepository usuarioRepository,
            HorarioNegocioRepository horarioNegocioRepository,
            HorarioBarberoRepository horarioBarberoRepository,
            CitaRepository citaRepository,
            PasswordEncoder passwordEncoder,
            UsuarioActualService usuarioActual) {
        this.barberoRepository = barberoRepository;
        this.servicioRepository = servicioRepository;
        this.negocioRepository = negocioRepository;
        this.usuarioRepository = usuarioRepository;
        this.horarioNegocioRepository = horarioNegocioRepository;
        this.horarioBarberoRepository = horarioBarberoRepository;
        this.citaRepository = citaRepository;
        this.passwordEncoder = passwordEncoder;
        this.usuarioActual = usuarioActual;
    }

    @Transactional(readOnly = true)
    public List<BarberoResponse> listar(UsuarioPrincipal principal) {
        Long negocioId = usuarioActual.negocioIdActivo(principal);
        return listarDeNegocio(negocioId);
    }

    @Transactional
    public BarberoResponse crear(UsuarioPrincipal principal, BarberoRequest solicitud) {
        Long negocioId = usuarioActual.negocioIdActivo(principal);
        Negocio negocio = negocioRepository.findById(negocioId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Negocio no encontrado"));

        verificarNombreDisponible(negocioId, solicitud.nombre(), null);

        Barbero barbero = new Barbero(
                negocio,
                solicitud.nombre(),
                solicitud.fotoUrl(),
                solicitud.activo(),
                solicitud.orden());
        barbero = barberoRepository.saveAndFlush(barbero);

        // Punto de partida: el barbero nuevo hereda el horario semanal del negocio (si tiene).
        copiarHorarioDelNegocio(negocio, barbero);

        if (solicitud.serviciosIds() != null) {
            aplicarServicios(negocioId, barbero, solicitud.serviciosIds());
        }
        return buscarEnListado(negocioId, barbero.getId());
    }

    @Transactional
    public BarberoResponse actualizar(UsuarioPrincipal principal, Long id, BarberoRequest solicitud) {
        Long negocioId = usuarioActual.negocioIdActivo(principal);
        Barbero barbero = barberoRepository.findByIdAndNegocioId(id, negocioId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Barbero no encontrado"));

        verificarNombreDisponible(negocioId, solicitud.nombre(), id);

        barbero.setNombre(solicitud.nombre());
        barbero.setFotoUrl(solicitud.fotoUrl());
        barbero.setActivo(solicitud.activo());
        barbero.setOrden(solicitud.orden());
        barberoRepository.saveAndFlush(barbero);

        // El nombre visible del usuario de acceso sigue al nombre del barbero.
        usuarioRepository.findByBarberoId(id).ifPresent(usuario -> usuario.setNombre(solicitud.nombre()));

        if (solicitud.serviciosIds() != null) {
            aplicarServicios(negocioId, barbero, solicitud.serviciosIds());
        }
        return buscarEnListado(negocioId, id);
    }

    @Transactional
    public void eliminar(UsuarioPrincipal principal, Long id) {
        Long negocioId = usuarioActual.negocioIdActivo(principal);
        Barbero barbero = barberoRepository.findByIdAndNegocioId(id, negocioId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Barbero no encontrado"));

        Optional<Usuario> acceso = usuarioRepository.findByBarberoId(id);
        if (acceso.isPresent()) {
            throw new ConflictoException("No se puede eliminar a " + barbero.getNombre()
                    + " porque tiene acceso al panel (" + acceso.get().getCorreo()
                    + "). Desactívalo si ya no atiende.");
        }
        if (citaRepository.existsByBarberoId(id)) {
            throw new ConflictoException("No se puede eliminar a " + barbero.getNombre()
                    + " porque tiene citas asociadas. Desactívalo si ya no atiende.");
        }
        try {
            barberoRepository.delete(barbero);
            barberoRepository.flush();
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictoException("No se puede eliminar a " + barbero.getNombre()
                    + " porque tiene citas asociadas o datos vinculados. Desactívalo si ya no atiende.");
        }
    }

    /**
     * Crea o actualiza el acceso al panel de un barbero: usuario con rol BARBERO, barbero_id
     * apuntando a este barbero, correo normalizado y contraseña BCrypt 12. Deja el usuario activo.
     */
    @Transactional
    public AccesoBarberoResponse guardarAcceso(
            UsuarioPrincipal principal, Long barberoId, AccesoBarberoRequest solicitud) {
        Long negocioId = usuarioActual.negocioIdActivo(principal);
        Barbero barbero = barberoRepository.findByIdAndNegocioId(barberoId, negocioId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Barbero no encontrado"));

        String correo = Usuario.normalizarCorreo(solicitud.correo());
        Optional<Usuario> existente = usuarioRepository.findByBarberoId(barberoId);

        if (existente.isPresent()) {
            Usuario usuario = existente.get();
            if (!usuario.getCorreo().equals(correo)
                    && usuarioRepository.existsByNegocioIdAndCorreo(negocioId, correo)) {
                throw new ConflictoException("Ya existe un usuario con ese correo en este negocio");
            }
            usuario.setCorreo(correo);
            usuario.setNombre(barbero.getNombre());
            usuario.setContrasenaHash(passwordEncoder.encode(solicitud.contrasena()));
            usuario.setRol(RolUsuario.BARBERO);
            usuario.setBarbero(barbero);
            usuario.setActivo(true);
            guardarAccesoTraduciendoConflicto(usuario);
            return new AccesoBarberoResponse(usuario.getCorreo());
        }

        if (usuarioRepository.existsByNegocioIdAndCorreo(negocioId, correo)) {
            throw new ConflictoException("Ya existe un usuario con ese correo en este negocio");
        }
        Usuario usuario = new Usuario(
                barbero.getNegocio(),
                correo,
                passwordEncoder.encode(solicitud.contrasena()),
                barbero.getNombre(),
                RolUsuario.BARBERO);
        usuario.setBarbero(barbero);
        usuario.setActivo(true);
        guardarAccesoTraduciendoConflicto(usuario);
        return new AccesoBarberoResponse(usuario.getCorreo());
    }

    /** Perfil del barbero autenticado; solo accesible con rol BARBERO y barbero activo. */
    @Transactional(readOnly = true)
    public BarberoPerfilResponse obtenerPerfil(UsuarioPrincipal principal) {
        Usuario usuario = usuarioActual.cargarBarberoActivo(principal);
        Barbero barbero = usuario.getBarbero();
        return new BarberoPerfilResponse(
                barbero.getId(),
                barbero.getNombre(),
                usuario.getCorreo(),
                barbero.getFotoUrl(),
                barbero.isActivo(),
                NegocioResponse.desde(usuario.getNegocio()));
    }

    // ------------------------------------------------------------------ Internos

    private List<BarberoResponse> listarDeNegocio(Long negocioId) {
        List<Barbero> barberos = barberoRepository.findByNegocioIdOrderByOrdenAscNombreAscIdAsc(negocioId);
        List<Servicio> servicios = servicioRepository.findByNegocioIdConBarberos(negocioId);
        Map<Long, Usuario> accesos = new HashMap<>();
        for (Usuario usuario : usuarioRepository.findByNegocioIdAndRol(negocioId, RolUsuario.BARBERO)) {
            if (usuario.getBarbero() != null) {
                accesos.put(usuario.getBarbero().getId(), usuario);
            }
        }
        List<BarberoResponse> respuesta = new ArrayList<>(barberos.size());
        for (Barbero barbero : barberos) {
            List<Long> serviciosIds = servicios.stream()
                    .filter(servicio -> servicio.getBarberos().stream()
                            .anyMatch(b -> b.getId().equals(barbero.getId())))
                    .map(Servicio::getId)
                    .toList();
            Usuario acceso = accesos.get(barbero.getId());
            respuesta.add(new BarberoResponse(
                    barbero.getId(),
                    barbero.getNombre(),
                    barbero.getFotoUrl(),
                    barbero.isActivo(),
                    barbero.getOrden(),
                    serviciosIds,
                    acceso == null ? null : new AccesoBarberoResponse(acceso.getCorreo())));
        }
        return respuesta;
    }

    private BarberoResponse buscarEnListado(Long negocioId, Long barberoId) {
        return listarDeNegocio(negocioId).stream()
                .filter(barbero -> barbero.id().equals(barberoId))
                .findFirst()
                .orElseThrow(() -> new RecursoNoEncontradoException("Barbero no encontrado"));
    }

    private void verificarNombreDisponible(Long negocioId, String nombre, Long idActual) {
        barberoRepository.findByNegocioIdAndNombre(negocioId, nombre).ifPresent(existente -> {
            if (idActual == null || !existente.getId().equals(idActual)) {
                throw new ConflictoException("Ya existe un barbero con ese nombre en el negocio");
            }
        });
    }

    /**
     * Reemplaza los servicios del barbero dentro del negocio. Un servicio de otro negocio o
     * inexistente responde 400 sin revelar cuál de las dos cosas.
     */
    private void aplicarServicios(Long negocioId, Barbero barbero, List<Long> serviciosIds) {
        Set<Long> deseados = new HashSet<>(serviciosIds);
        List<Servicio> servicios = servicioRepository.findByNegocioIdConBarberos(negocioId);
        Set<Long> existentes = new HashSet<>();
        for (Servicio servicio : servicios) {
            existentes.add(servicio.getId());
        }
        if (!existentes.containsAll(deseados)) {
            throw new SolicitudInvalidaException("Uno o más servicios no existen en este negocio");
        }
        for (Servicio servicio : servicios) {
            boolean debe = deseados.contains(servicio.getId());
            boolean tiene = servicio.getBarberos().stream()
                    .anyMatch(b -> b.getId().equals(barbero.getId()));
            if (debe && !tiene) {
                servicio.getBarberos().add(barbero);
            } else if (!debe && tiene) {
                servicio.getBarberos().removeIf(b -> b.getId().equals(barbero.getId()));
            }
        }
        servicioRepository.flush();
    }

    /**
     * Copia los tramos del horario del negocio a {@code horario_barbero}. Si el negocio no tiene
     * tramos, el barbero queda sin horario (todos los días cerrados).
     */
    private void copiarHorarioDelNegocio(Negocio negocio, Barbero barbero) {
        List<HorarioNegocio> tramos = horarioNegocioRepository
                .findByNegocioIdOrderByDiaSemanaAscHoraInicioAscIdAsc(negocio.getId());
        if (tramos.isEmpty()) {
            return;
        }
        List<HorarioBarbero> copia = new ArrayList<>(tramos.size());
        for (HorarioNegocio tramo : tramos) {
            copia.add(new HorarioBarbero(
                    negocio, barbero, tramo.getDiaSemana(), tramo.getHoraInicio(), tramo.getHoraFin()));
        }
        horarioBarberoRepository.saveAll(copia);
    }

    private void guardarAccesoTraduciendoConflicto(Usuario usuario) {
        try {
            usuarioRepository.saveAndFlush(usuario);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictoException("Ya existe un usuario con ese correo en este negocio");
        }
    }
}
