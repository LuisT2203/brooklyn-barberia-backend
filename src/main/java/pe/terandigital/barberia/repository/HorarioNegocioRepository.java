package pe.terandigital.barberia.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import pe.terandigital.barberia.model.HorarioNegocio;
public interface HorarioNegocioRepository extends JpaRepository<HorarioNegocio, Long> {

    List<HorarioNegocio> findByNegocioIdOrderByDiaSemanaAscHoraInicioAscIdAsc(Long negocioId);

    void deleteByNegocioId(Long negocioId);
}
