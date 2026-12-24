package pe.terandigital.barberia.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.model.EstadoCita;
public interface CitaRepository extends JpaRepository<Cita, Long> {

    Optional<Cita> findByIdAndNegocioId(Long id, Long negocioId);

    @Query("""
            select c from Cita c
            join fetch c.cliente
            join fetch c.barbero
            where c.id = :id and c.negocio.id = :negocioId
            """)
    Optional<Cita> findByIdConDetalle(@Param("id") Long id, @Param("negocioId") Long negocioId);

    @Query("""
            select c from Cita c
            join fetch c.cliente
            join fetch c.barbero
            where c.id = :id and c.negocio.id = :negocioId and c.barbero.id = :barberoId
            """)
    Optional<Cita> findByIdConDetalleDeBarbero(
            @Param("id") Long id, @Param("negocioId") Long negocioId, @Param("barberoId") Long barberoId);

    @Query("""
            select c from Cita c
            join fetch c.cliente
            join fetch c.barbero
            where c.negocio.id = :negocioId
              and c.inicio >= :desde and c.inicio < :hasta
            order by c.inicio asc, c.id asc
            """)
    List<Cita> delDia(@Param("negocioId") Long negocioId, @Param("desde") Instant desde, @Param("hasta") Instant hasta);

    @Query("""
            select c from Cita c
            join fetch c.cliente
            join fetch c.barbero
            where c.negocio.id = :negocioId
              and c.barbero.id = :barberoId
              and c.inicio >= :desde and c.inicio < :hasta
            order by c.inicio asc, c.id asc
            """)
    List<Cita> delDiaDeBarbero(
            @Param("negocioId") Long negocioId,
            @Param("barberoId") Long barberoId,
            @Param("desde") Instant desde,
            @Param("hasta") Instant hasta);

    /** Citas del negocio en un rango UTC [desde, hasta), con cliente y barbero, para estadísticas. */
    @Query("""
            select c from Cita c
            join fetch c.cliente
            join fetch c.barbero
            where c.negocio.id = :negocioId
              and c.inicio >= :desde and c.inicio < :hasta
            order by c.inicio asc, c.id asc
            """)
    List<Cita> delRango(
            @Param("negocioId") Long negocioId,
            @Param("desde") Instant desde,
            @Param("hasta") Instant hasta);

    /**
     * Primera cita COMPLETADA (inicio más antiguo) de cada cliente indicado dentro del negocio.
     * Base para distinguir clientes nuevos y recurrentes en las estadísticas.
     */
    @Query("""
            select c.cliente.id, min(c.inicio) from Cita c
            where c.negocio.id = :negocioId
              and c.estado = :estado
              and c.cliente.id in :clienteIds
            group by c.cliente.id
            """)
    List<Object[]> primeraCitaCompletadaPorClientes(
            @Param("negocioId") Long negocioId,
            @Param("estado") EstadoCita estado,
            @Param("clienteIds") Collection<Long> clienteIds);

    /** Citas activas que se solapan con [inicio, fin) para calcular disponibilidad (sin lock). */
    @Query("""
            select c from Cita c
            where c.barbero.id = :barberoId
              and c.estado in :estados
              and c.inicio < :fin and c.fin > :inicio
            order by c.inicio asc, c.id asc
            """)
    List<Cita> buscarActivasQueSolapan(
            @Param("barberoId") Long barberoId,
            @Param("estados") Collection<EstadoCita> estados,
            @Param("inicio") Instant inicio,
            @Param("fin") Instant fin);

    /**
     * Citas activas que se solapan con [inicio, fin) para el control anti-solape. Es una lectura
     * con bloqueo (SELECT ... FOR UPDATE) para ver siempre lo último confirmado dentro de la
     * transacción que ya bloqueó la fila del barbero. {@code excluirId} = -1 al crear.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select c from Cita c
            where c.barbero.id = :barberoId
              and c.estado in :estados
              and c.inicio < :fin and c.fin > :inicio
              and c.id <> :excluirId
            order by c.inicio asc, c.id asc
            """)
    List<Cita> buscarSolapadasActivasParaActualizar(
            @Param("barberoId") Long barberoId,
            @Param("estados") Collection<EstadoCita> estados,
            @Param("inicio") Instant inicio,
            @Param("fin") Instant fin,
            @Param("excluirId") Long excluirId);

    @Query("""
            select c from Cita c
            join fetch c.cliente
            join fetch c.barbero
            join fetch c.servicio
            join fetch c.negocio
            where c.gestionToken = :token
            """)
    Optional<Cita> findByGestionTokenConDetalle(@Param("token") String token);

    /** Bloquea la fila de la cita (SELECT ... FOR UPDATE) para acciones públicas por token. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Cita c where c.id = :id")
    Optional<Cita> bloquearPorId(@Param("id") Long id);

    /** Citas PENDIENTE con retención vencida, bloqueadas para el job de expiración. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select c from Cita c
            where c.estado = :estado
              and c.retencionHasta is not null
              and c.retencionHasta <= :ahora
            order by c.id asc
            """)
    List<Cita> buscarParaExpirar(
            @Param("estado") EstadoCita estado, @Param("ahora") Instant ahora);

    /** Citas activas futuras de un cliente (fin > ahora): base del tope por teléfono (RN-05). */
    @Query("""
            select count(c) from Cita c
            where c.cliente.id = :clienteId
              and c.estado in :estados
              and c.fin > :ahora
            """)
    long contarActivasFuturas(
            @Param("clienteId") Long clienteId,
            @Param("estados") Collection<EstadoCita> estados,
            @Param("ahora") Instant ahora);

    List<Cita> findByClienteIdOrderByInicioDescIdDesc(Long clienteId);

    long countByNegocioId(Long negocioId);

    long countByClienteId(Long clienteId);

    boolean existsByServicioId(Long servicioId);

    boolean existsByBarberoId(Long barberoId);

    @Query("""
            select c.cliente.id, count(c) from Cita c
            where c.cliente.id in :ids
            group by c.cliente.id
            """)
    List<Object[]> contarPorClientes(@Param("ids") Collection<Long> ids);

    /** Última cita (inicio) por cliente del negocio, excluyendo estados que no son actividad. */
    @Query("""
            select c.cliente.id, max(c.inicio) from Cita c
            where c.negocio.id = :negocioId and c.estado not in :excluidos
            group by c.cliente.id
            """)
    List<Object[]> ultimaCitaPorCliente(
            @Param("negocioId") Long negocioId, @Param("excluidos") Collection<EstadoCita> excluidos);

    /** Próxima cita futura (PENDIENTE/CONFIRMADA) de un cliente para la tarjeta pública. */
    @Query("""
            select c from Cita c
            join fetch c.barbero
            where c.cliente.id = :clienteId
              and c.negocio.id = :negocioId
              and c.estado in :estados
              and c.inicio > :ahora
            order by c.inicio asc, c.id asc
            """)
    List<Cita> proximasCitasDeCliente(
            @Param("clienteId") Long clienteId,
            @Param("negocioId") Long negocioId,
            @Param("estados") Collection<EstadoCita> estados,
            @Param("ahora") Instant ahora,
            org.springframework.data.domain.Pageable limite);

    /** Reservas públicas PENDIENTE vigentes (futuras y con retención no vencida) para avisar al dueño. */
    @Query("""
            select c from Cita c
            join fetch c.cliente
            join fetch c.barbero
            where c.negocio.id = :negocioId
              and c.estado = :estado
              and c.inicio > :ahora
              and (c.retencionHasta is null or c.retencionHasta > :ahora)
            order by c.inicio asc, c.id asc
            """)
    List<Cita> pendientesVigentes(
            @Param("negocioId") Long negocioId,
            @Param("estado") EstadoCita estado,
            @Param("ahora") Instant ahora);

    /** Reservas públicas PENDIENTE vigentes de un barbero para avisar en su propia agenda. */
    @Query("""
            select c from Cita c
            join fetch c.cliente
            join fetch c.barbero
            where c.negocio.id = :negocioId
              and c.barbero.id = :barberoId
              and c.estado = :estado
              and c.inicio > :ahora
              and (c.retencionHasta is null or c.retencionHasta > :ahora)
            order by c.inicio asc, c.id asc
            """)
    List<Cita> pendientesVigentesDeBarbero(
            @Param("negocioId") Long negocioId,
            @Param("barberoId") Long barberoId,
            @Param("estado") EstadoCita estado,
            @Param("ahora") Instant ahora);
}
