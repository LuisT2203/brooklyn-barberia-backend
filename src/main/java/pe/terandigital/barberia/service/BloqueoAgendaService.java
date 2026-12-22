package pe.terandigital.barberia.service;

import java.time.ZoneId;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.terandigital.barberia.security.UsuarioPrincipal;
import pe.terandigital.barberia.model.Barbero;
import pe.terandigital.barberia.repository.BarberoRepository;
import pe.terandigital.barberia.exception.RecursoNoEncontradoException;
import pe.terandigital.barberia.exception.SolicitudInvalidaException;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.repository.NegocioRepository;

import pe.terandigital.barberia.dto.BloqueoRequest;
import pe.terandigital.barberia.dto.BloqueoResponse;
import pe.terandigital.barberia.model.Bloqueo;
import pe.terandigital.barberia.repository.BloqueoRepository;
import pe.terandigital.barberia.util.TiempoNegocio;
/**
 * Bloqueos de agenda del negocio (barberoId null = todo el negocio) o de un barbero concreto.
 * La API trabaja en fecha-hora local del negocio; la base guarda UTC.
 */
@Service
public class BloqueoAgendaService {

    private final BloqueoRepository bloqueoRepository;
    private final BarberoRepository barberoRepository;
    private final NegocioRepository negocioRepository;
    private final UsuarioActualService usuarioActual;

    public BloqueoAgendaService(
            BloqueoRepository bloqueoRepository,
            BarberoRepository barberoRepository,
            NegocioRepository negocioRepository,
            UsuarioActualService usuarioActual) {
        this.bloqueoRepository = bloqueoRepository;
        this.barberoRepository = barberoRepository;
        this.negocioRepository = negocioRepository;
        this.usuarioActual = usuarioActual;
    }

    @Transactional(readOnly = true)
    public List<BloqueoResponse> listar(UsuarioPrincipal principal) {
        Long negocioId = usuarioActual.negocioIdActivo(principal);
        Negocio negocio = cargarNegocio(negocioId);
        ZoneId zona = TiempoNegocio.zona(negocio.getZonaHoraria());
        return bloqueoRepository.findByNegocioIdConBarbero(negocioId).stream()
                .map(bloqueo -> BloqueoResponse.desde(bloqueo, zona))
                .toList();
    }

    @Transactional
    public BloqueoResponse crear(UsuarioPrincipal principal, BloqueoRequest solicitud) {
        Long negocioId = usuarioActual.negocioIdActivo(principal);
        Negocio negocio = cargarNegocio(negocioId);

        if (solicitud.inicio() == null || solicitud.fin() == null || !solicitud.inicio().isBefore(solicitud.fin())) {
            throw new SolicitudInvalidaException(
                    "La fecha y hora de inicio debe ser anterior a la fecha y hora de fin");
        }

        Barbero barbero = null;
        if (solicitud.barberoId() != null) {
            barbero = barberoRepository.findByIdAndNegocioId(solicitud.barberoId(), negocioId)
                    .orElseThrow(() -> new RecursoNoEncontradoException("Barbero no encontrado"));
        }

        ZoneId zona = TiempoNegocio.zona(negocio.getZonaHoraria());
        Bloqueo bloqueo = new Bloqueo(
                negocio,
                barbero,
                TiempoNegocio.aUtc(solicitud.inicio(), zona),
                TiempoNegocio.aUtc(solicitud.fin(), zona),
                solicitud.motivo());
        Bloqueo guardado = bloqueoRepository.saveAndFlush(bloqueo);
        return BloqueoResponse.desde(guardado, zona);
    }

    @Transactional
    public void eliminar(UsuarioPrincipal principal, Long id) {
        Long negocioId = usuarioActual.negocioIdActivo(principal);
        Bloqueo bloqueo = bloqueoRepository.findByIdAndNegocioId(id, negocioId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Bloqueo no encontrado"));
        bloqueoRepository.delete(bloqueo);
        bloqueoRepository.flush();
    }

    private Negocio cargarNegocio(Long negocioId) {
        return negocioRepository.findById(negocioId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Negocio no encontrado"));
    }
}
