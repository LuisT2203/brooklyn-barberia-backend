package pe.terandigital.barberia.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import pe.terandigital.barberia.model.Barbero;
public interface BarberoRepository extends JpaRepository<Barbero, Long> {

    List<Barbero> findByNegocioIdOrderByOrdenAscNombreAscIdAsc(Long negocioId);

    /**
     * Bloquea la fila del barbero (SELECT ... FOR UPDATE) para serializar la comprobación de
     * solapes y la inserción/reprogramación de citas (RN-04, RF-SE-05). Debe llamarse dentro de
     * una transacción.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Barbero b where b.id = :id")
    Optional<Barbero> bloquearPorId(@Param("id") Long id);

    List<Barbero> findByNegocioIdAndActivoTrueOrderByOrdenAscNombreAscIdAsc(Long negocioId);

    Optional<Barbero> findByIdAndNegocioId(Long id, Long negocioId);

    Optional<Barbero> findByNegocioIdAndNombre(Long negocioId, String nombre);

    List<Barbero> findByNegocioIdAndIdIn(Long negocioId, Collection<Long> ids);
}
