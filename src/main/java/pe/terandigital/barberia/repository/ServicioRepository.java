package pe.terandigital.barberia.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import pe.terandigital.barberia.model.Servicio;
public interface ServicioRepository extends JpaRepository<Servicio, Long> {

    List<Servicio> findByNegocioIdOrderByOrdenAscNombreAscIdAsc(Long negocioId);

    List<Servicio> findByNegocioIdAndActivoTrueOrderByOrdenAscNombreAscIdAsc(Long negocioId);

    Optional<Servicio> findByIdAndNegocioId(Long id, Long negocioId);

    Optional<Servicio> findByNegocioIdAndNombre(Long negocioId, String nombre);

    @Query("""
            select distinct s from Servicio s
            left join fetch s.barberos
            where s.negocio.id = :negocioId
            order by s.orden asc, s.nombre asc, s.id asc
            """)
    List<Servicio> findByNegocioIdConBarberos(@Param("negocioId") Long negocioId);

    List<Servicio> findByNegocioIdAndIdIn(Long negocioId, Collection<Long> ids);

    /**
     * Inserta un vínculo en servicio_barbero sin fallar si ya existe (INSERT IGNORE de MySQL).
     * Se usa en el seed para que sea idempotente sin depender de colecciones lazy.
     */
    @Modifying
    @Transactional
    @Query(value = "INSERT IGNORE INTO servicio_barbero (servicio_id, barbero_id) VALUES (:servicioId, :barberoId)",
            nativeQuery = true)
    void insertarVinculoSiFalta(@Param("servicioId") Long servicioId, @Param("barberoId") Long barberoId);
}
