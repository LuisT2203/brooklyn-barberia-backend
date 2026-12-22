package pe.terandigital.barberia.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import pe.terandigital.barberia.model.HorarioBarbero;
public interface HorarioBarberoRepository extends JpaRepository<HorarioBarbero, Long> {

    List<HorarioBarbero> findByNegocioIdAndBarberoIdOrderByDiaSemanaAscHoraInicioAscIdAsc(
            Long negocioId, Long barberoId);

    List<HorarioBarbero> findByNegocioIdOrderByBarberoIdAscDiaSemanaAscHoraInicioAscIdAsc(Long negocioId);

    void deleteByNegocioIdAndBarberoId(Long negocioId, Long barberoId);
}
