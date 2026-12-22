package pe.terandigital.barberia.service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.terandigital.barberia.dto.ReservaPendienteDto;
import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.model.EstadoCita;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.model.Usuario;
import pe.terandigital.barberia.repository.CitaRepository;
import pe.terandigital.barberia.security.UsuarioPrincipal;
import pe.terandigital.barberia.util.TiempoNegocio;

/**
 * Avisos internos de reservas públicas pendientes de confirmar. No modifica datos ni crea
 * notificaciones persistentes: consulta las citas PENDIENTE vigentes (inicio futuro y retención
 * no vencida) para que el panel del dueño o la agenda del barbero puedan avisar y confirmar.
 * Solo devuelve los datos mínimos de agenda (sin teléfono ni IDs internos de cliente).
 */
@Service
public class ReservaPendienteService {

    private final CitaRepository citaRepository;
    private final UsuarioActualService usuarioActual;
    private final Clock reloj;

    public ReservaPendienteService(
            CitaRepository citaRepository, UsuarioActualService usuarioActual, Clock reloj) {
        this.citaRepository = citaRepository;
        this.usuarioActual = usuarioActual;
        this.reloj = reloj;
    }

    @Transactional(readOnly = true)
    public List<ReservaPendienteDto> pendientesAdmin(UsuarioPrincipal principal) {
        Usuario usuario = usuarioActual.cargarActivo(principal);
        Negocio negocio = usuario.getNegocio();
        return pendientes(
                citaRepository.pendientesVigentes(
                        negocio.getId(), EstadoCita.PENDIENTE, Instant.now(reloj)),
                negocio);
    }

    @Transactional(readOnly = true)
    public List<ReservaPendienteDto> pendientesBarbero(UsuarioPrincipal principal) {
        Usuario usuario = usuarioActual.cargarBarberoActivo(principal);
        Negocio negocio = usuario.getNegocio();
        return pendientes(
                citaRepository.pendientesVigentesDeBarbero(
                        negocio.getId(),
                        usuario.getBarbero().getId(),
                        EstadoCita.PENDIENTE,
                        Instant.now(reloj)),
                negocio);
    }

    private List<ReservaPendienteDto> pendientes(List<Cita> citas, Negocio negocio) {
        ZoneId zona = TiempoNegocio.zona(negocio.getZonaHoraria());
        return citas.stream().map(cita -> ReservaPendienteDto.desde(cita, zona)).toList();
    }
}
