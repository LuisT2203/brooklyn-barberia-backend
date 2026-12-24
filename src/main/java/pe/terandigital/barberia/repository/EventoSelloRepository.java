package pe.terandigital.barberia.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import pe.terandigital.barberia.model.EventoSello;
public interface EventoSelloRepository extends JpaRepository<EventoSello, Long> {

    /** Saldo de sellos del cliente: SUM(delta), 0 si no tiene eventos. */
    @Query("select coalesce(sum(e.delta), 0) from EventoSello e where e.cliente.id = :clienteId")
    long sumarDeltaPorCliente(@Param("clienteId") Long clienteId);

    /** Suma de deltas agrupada por cliente, para listas del panel. */
    @Query("""
            select e.cliente.id, coalesce(sum(e.delta), 0) from EventoSello e
            where e.cliente.id in :clienteIds
            group by e.cliente.id
            """)
    List<Object[]> sumarDeltaPorClientes(@Param("clienteIds") Collection<Long> clienteIds);

    /** Última fecha de evento de sello por cliente del negocio. */
    @Query("""
            select e.cliente.id, max(e.creadoEn) from EventoSello e
            where e.negocio.id = :negocioId
            group by e.cliente.id
            """)
    List<Object[]> ultimoEventoPorCliente(@Param("negocioId") Long negocioId);

    @Query("""
            select e from EventoSello e
            left join fetch e.usuario
            left join fetch e.servicio
            left join fetch e.barbero
            left join fetch e.cita
            where e.negocio.id = :negocioId and e.cliente.id = :clienteId
            order by e.creadoEn desc, e.id desc
            """)
    List<EventoSello> historialDeCliente(
            @Param("negocioId") Long negocioId, @Param("clienteId") Long clienteId);

    @Query("""
            select e from EventoSello e
            left join fetch e.usuario
            left join fetch e.servicio
            left join fetch e.barbero
            left join fetch e.cita
            where e.claveIdempotencia = :clave
            """)
    Optional<EventoSello> buscarPorClaveConDetalle(@Param("clave") String clave);

    Optional<EventoSello> findByClaveIdempotencia(String claveIdempotencia);

    boolean existsByCitaId(Long citaId);

    /** Eventos de fidelidad del negocio creados en un rango UTC [desde, hasta), para estadísticas. */
    @Query("""
            select e from EventoSello e
            where e.negocio.id = :negocioId
              and e.creadoEn >= :desde and e.creadoEn < :hasta
            order by e.creadoEn asc, e.id asc
            """)
    List<EventoSello> delRango(
            @Param("negocioId") Long negocioId,
            @Param("desde") java.time.Instant desde,
            @Param("hasta") java.time.Instant hasta);
}
