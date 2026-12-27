package pe.terandigital.barberia.service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.model.EstadoCita;
import pe.terandigital.barberia.repository.CitaRepository;
/**
 * Job de expiración de reservas públicas: pasa a EXPIRADA las citas PENDIENTE cuya retención
 * venció ({@code retencion_hasta <= ahora}) y audita {@code cita.expirar} con usuario NULL.
 * Las citas CONFIRMADA, EN_ATENCION o cerradas no se tocan. Se puede invocar desde las pruebas
 * con un instante explícito, sin esperar al scheduler.
 */
@Service
public class ExpiracionCitasService {

    private final CitaRepository citaRepository;
    private final AuditoriaService auditoriaService;
    private final NotificacionService notificacionService;
    private final Clock reloj;

    public ExpiracionCitasService(
            CitaRepository citaRepository,
            AuditoriaService auditoriaService,
            NotificacionService notificacionService,
            Clock reloj) {
        this.citaRepository = citaRepository;
        this.auditoriaService = auditoriaService;
        this.notificacionService = notificacionService;
        this.reloj = reloj;
    }

    @Transactional
    public int expirarVencidas() {
        return expirarVencidas(reloj.instant().truncatedTo(ChronoUnit.SECONDS));
    }

    /**
     * Expira las reservas PENDIENTE con retención vencida hasta {@code ahora} (inclusive).
     *
     * @return cantidad de citas expiradas.
     */
    @Transactional
    public int expirarVencidas(Instant ahora) {
        if (ahora == null) {
            throw new IllegalArgumentException("El instante es obligatorio");
        }
        List<Cita> vencidas = citaRepository.buscarParaExpirar(EstadoCita.PENDIENTE, ahora);
        int total = 0;
        for (Cita cita : vencidas) {
            cita.setEstado(EstadoCita.EXPIRADA);
            cita.setActualizadoEn(ahora);
            citaRepository.saveAndFlush(cita);

            Map<String, Object> datos = new LinkedHashMap<>();
            datos.put("citaId", cita.getId());
            datos.put("estadoAnterior", EstadoCita.PENDIENTE.name());
            datos.put("estado", EstadoCita.EXPIRADA.name());
            datos.put("retencionHasta", cita.getRetencionHasta() == null
                    ? null
                    : cita.getRetencionHasta().toString());
            auditoriaService.registrar(
                    cita.getNegocio().getId(), null, "cita.expirar", "cita", cita.getId(), datos);
            notificacionService.cancelarPendientesDeCita(cita.getId(), ahora);
            total++;
        }
        return total;
    }
}
