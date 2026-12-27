package pe.terandigital.barberia.repository;

import java.time.Instant;
import java.util.List;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import pe.terandigital.barberia.model.CodigoWhatsApp;
import pe.terandigital.barberia.model.PropositoCodigoWhatsApp;

/**
 * Acceso a los códigos OTP de WhatsApp. Las lecturas de códigos activos usan bloqueo
 * pesimista para serializar verificación, reenvío y emisión sobre el mismo teléfono.
 */
public interface CodigoWhatsAppRepository extends JpaRepository<CodigoWhatsApp, Long> {

    /** Códigos aún no consumidos/invalidados del teléfono y propósito, bloqueados para actualizar. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select c from CodigoWhatsApp c
            where c.negocio.id = :negocioId
              and c.telefonoE164 = :telefonoE164
              and c.proposito = :proposito
              and c.consumidoEn is null
            order by c.creadoEn desc, c.id desc
            """)
    List<CodigoWhatsApp> buscarActivosParaActualizar(
            @Param("negocioId") Long negocioId,
            @Param("telefonoE164") String telefonoE164,
            @Param("proposito") PropositoCodigoWhatsApp proposito);

    /** Último envío exitoso registrado para el teléfono y propósito (cualquier código). */
    @Query("""
            select max(c.ultimoEnvioEn) from CodigoWhatsApp c
            where c.negocio.id = :negocioId
              and c.telefonoE164 = :telefonoE164
              and c.proposito = :proposito
            """)
    Instant buscarUltimoEnvio(
            @Param("negocioId") Long negocioId,
            @Param("telefonoE164") String telefonoE164,
            @Param("proposito") PropositoCodigoWhatsApp proposito);

    /** Cantidad de códigos creados para el teléfono y propósito después de {@code desde}. */
    @Query("""
            select count(c) from CodigoWhatsApp c
            where c.negocio.id = :negocioId
              and c.telefonoE164 = :telefonoE164
              and c.proposito = :proposito
              and c.creadoEn > :desde
            """)
    long contarCreadosDesde(
            @Param("negocioId") Long negocioId,
            @Param("telefonoE164") String telefonoE164,
            @Param("proposito") PropositoCodigoWhatsApp proposito,
            @Param("desde") Instant desde);

    /** Creación más antigua aún dentro de la ventana, para calcular el Retry-After del límite. */
    @Query("""
            select min(c.creadoEn) from CodigoWhatsApp c
            where c.negocio.id = :negocioId
              and c.telefonoE164 = :telefonoE164
              and c.proposito = :proposito
              and c.creadoEn > :desde
            """)
    Instant buscarPrimeroCreadoDesde(
            @Param("negocioId") Long negocioId,
            @Param("telefonoE164") String telefonoE164,
            @Param("proposito") PropositoCodigoWhatsApp proposito,
            @Param("desde") Instant desde);
}
