package pe.terandigital.barberia.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import pe.terandigital.barberia.model.Auditoria;
public interface AuditoriaRepository extends JpaRepository<Auditoria, Long> {

    List<Auditoria> findByNegocioIdAndEntidadAndEntidadIdOrderByCreadoEnAscIdAsc(
            Long negocioId, String entidad, Long entidadId);

    List<Auditoria> findByNegocioIdOrderByCreadoEnAscIdAsc(Long negocioId);

    /** �ltimos inicios de sesi�n (u otra acci�n puntual) del negocio, m�s recientes primero. */
    List<Auditoria> findTop50ByNegocioIdAndAccionOrderByCreadoEnDescIdDesc(
            Long negocioId, String accion);
}
