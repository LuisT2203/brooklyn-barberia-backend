package pe.terandigital.barberia.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import pe.terandigital.barberia.model.Pantalla;
public interface PantallaRepository extends JpaRepository<Pantalla, Long> {

    Optional<Pantalla> findByNegocioId(Long negocioId);

    @Query("""
            select p from Pantalla p
            join fetch p.negocio
            where p.tokenHash = :tokenHash
            """)
    Optional<Pantalla> findByTokenHashConNegocio(@Param("tokenHash") String tokenHash);

    Optional<Pantalla> findByVinculacionSolicitudHash(String vinculacionSolicitudHash);

    boolean existsByVinculacionCodigoHash(String vinculacionCodigoHash);
}
