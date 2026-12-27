package pe.terandigital.barberia.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import pe.terandigital.barberia.model.EstadoNotificacion;
import pe.terandigital.barberia.model.Notificacion;

/**
 * Acceso al outbox de notificaciones. Las lecturas para reclamar despacho o cancelar usan
 * bloqueo pesimista para serializar despachos concurrentes y reprogramaciones.
 */
public interface NotificacionRepository extends JpaRepository<Notificacion, Long> {

    Optional<Notificacion> findByIdempotencyKey(String idempotencyKey);

    /** Lote de notificaciones PENDIENTE ya vencidas, bloqueadas para pasar a ENVIANDO. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select n from Notificacion n
            where n.estado = :estado
              and n.programadoPara <= :ahora
            order by n.programadoPara asc, n.id asc
            """)
    List<Notificacion> buscarPendientesParaReclamar(
            @Param("estado") EstadoNotificacion estado,
            @Param("ahora") Instant ahora,
            Pageable limite);

    /** Notificaciones de una cita en un estado concreto, bloqueadas para actualizar. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select n from Notificacion n
            where n.cita.id = :citaId
              and n.estado = :estado
            order by n.id asc
            """)
    List<Notificacion> buscarPorCitaYEstadoParaActualizar(
            @Param("citaId") Long citaId,
            @Param("estado") EstadoNotificacion estado);

    /** Notificaciones PENDIENTE de un cliente o teléfono, bloqueadas para cancelar por opt-out. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select n from Notificacion n
            where n.estado = :estado
              and (n.cliente.id = :clienteId or n.telefonoE164 = :telefonoE164)
            order by n.id asc
            """)
    List<Notificacion> buscarPendientesPorClienteOTelefonoParaActualizar(
            @Param("estado") EstadoNotificacion estado,
            @Param("clienteId") Long clienteId,
            @Param("telefonoE164") String telefonoE164);

    /** Notificaciones ENVIANDO con lease vencido (actualizado_en <= limite), bloqueadas para rescate. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select n from Notificacion n
            where n.estado = :estado and n.actualizadoEn <= :limite
            order by n.id asc
            """)
    List<Notificacion> buscarEnviandoAtascadasParaActualizar(
            @Param("estado") EstadoNotificacion estado,
            @Param("limite") Instant limite,
            Pageable pagina);

    Optional<Notificacion> findFirstByProveedorMessageIdOrderByIdDesc(String proveedorMessageId);

    Optional<Notificacion> findFirstByWamidOrderByIdDesc(String wamid);
}
