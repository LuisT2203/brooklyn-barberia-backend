package pe.terandigital.barberia.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import pe.terandigital.barberia.model.Negocio;
public interface NegocioRepository extends JpaRepository<Negocio, Long> {

    Optional<Negocio> findBySlug(String slug);

    Optional<Negocio> findFirstByOrderByIdAsc();
}
