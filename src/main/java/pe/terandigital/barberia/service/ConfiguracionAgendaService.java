package pe.terandigital.barberia.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.terandigital.barberia.security.UsuarioPrincipal;
import pe.terandigital.barberia.exception.RecursoNoEncontradoException;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.repository.NegocioRepository;

import pe.terandigital.barberia.dto.AgendaConfiguracionRequest;
import pe.terandigital.barberia.dto.AgendaConfiguracionResponse;
/**
 * Lectura y actualización de los parámetros de agenda del negocio autenticado. El negocio sale
 * siempre de la sesión, nunca de parámetros del request.
 */
@Service
public class ConfiguracionAgendaService {

    private final NegocioRepository negocioRepository;
    private final UsuarioActualService usuarioActual;

    public ConfiguracionAgendaService(
            NegocioRepository negocioRepository, UsuarioActualService usuarioActual) {
        this.negocioRepository = negocioRepository;
        this.usuarioActual = usuarioActual;
    }

    @Transactional(readOnly = true)
    public AgendaConfiguracionResponse obtener(UsuarioPrincipal principal) {
        Long negocioId = usuarioActual.negocioIdActivo(principal);
        return AgendaConfiguracionResponse.desde(cargarNegocio(negocioId));
    }

    @Transactional
    public AgendaConfiguracionResponse actualizar(
            UsuarioPrincipal principal, AgendaConfiguracionRequest solicitud) {
        Long negocioId = usuarioActual.negocioIdActivo(principal);
        Negocio negocio = cargarNegocio(negocioId);

        negocio.setAgendaPublicaActiva(solicitud.agendaPublicaActiva());
        negocio.setRetencionMin(solicitud.retencionMin());
        negocio.setGranularidadMin(solicitud.granularidadMin());
        negocio.setAntelacionMinimaMin(solicitud.antelacionMinimaMin());
        negocio.setHorizonteDias(solicitud.horizonteDias());
        negocio.setVentanaCancelacionMin(solicitud.ventanaCancelacionMin());
        negocio.setMaxCitasActivasTelefono(solicitud.maxCitasActivasTelefono());
        negocio.setUmbralNoShows(solicitud.umbralNoShows());
        negocio.setResenaCooldownDias(solicitud.resenaCooldownDias());

        Negocio guardado = negocioRepository.saveAndFlush(negocio);
        return AgendaConfiguracionResponse.desde(guardado);
    }

    private Negocio cargarNegocio(Long negocioId) {
        return negocioRepository.findById(negocioId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Negocio no encontrado"));
    }
}
