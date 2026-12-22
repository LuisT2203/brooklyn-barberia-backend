package pe.terandigital.barberia.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import pe.terandigital.barberia.model.TarjetaFidelidad;
public interface TarjetaFidelidadRepository extends JpaRepository<TarjetaFidelidad, Long> {

    Optional<TarjetaFidelidad> findByNegocioId(Long negocioId);
}
