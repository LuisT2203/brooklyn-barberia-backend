package pe.terandigital.barberia.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import pe.terandigital.barberia.model.Bloqueo;
public interface BloqueoRepository extends JpaRepository<Bloqueo, Long> {

    @Query("""
            select b from Bloqueo b left join fetch b.barbero
            where b.negocio.id = :negocioId
            order by b.inicio asc, b.id asc
            """)
    List<Bloqueo> findByNegocioIdConBarbero(@Param("negocioId") Long negocioId);

    Optional<Bloqueo> findByIdAndNegocioId(Long id, Long negocioId);

    List<Bloqueo> findByNegocioIdAndBarberoIdOrderByInicioAsc(Long negocioId, Long barberoId);

    List<Bloqueo> findByNegocioIdOrderByInicioAsc(Long negocioId);

    /**
     * Bloqueos que aplican a un barbero (los del negocio con barbero null y los propios) y que
     * se superponen con el rango UTC [inicio, fin).
     */
    @Query("""
            select b from Bloqueo b
            where b.negocio.id = :negocioId
              and (b.barbero is null or b.barbero.id = :barberoId)
              and b.inicio < :fin and b.fin > :inicio
            order by b.inicio asc, b.id asc
            """)
    List<Bloqueo> buscarAplicablesQueSolapan(
            @Param("negocioId") Long negocioId,
            @Param("barberoId") Long barberoId,
            @Param("inicio") Instant inicio,
            @Param("fin") Instant fin);
}
