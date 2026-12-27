package pe.terandigital.barberia.repository;

import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import pe.terandigital.barberia.model.Cliente;
public interface ClienteRepository extends JpaRepository<Cliente, Long> {

    Optional<Cliente> findByIdAndNegocioId(Long id, Long negocioId);

    Optional<Cliente> findByNegocioIdAndTelefonoE164(Long negocioId, String telefonoE164);

    /**
     * Busca al cliente por teléfono dentro del negocio y bloquea su fila (SELECT ... FOR UPDATE)
     * para serializar reservas simultáneas del mismo teléfono y hacer cumplir el tope de citas
     * activas (RN-05). Debe llamarse dentro de una transacción.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select c from Cliente c
            where c.negocio.id = :negocioId and c.telefonoE164 = :telefonoE164
            """)
    Optional<Cliente> buscarPorTelefonoParaActualizar(
            @Param("negocioId") Long negocioId, @Param("telefonoE164") String telefonoE164);

    /** Clientes de cualquier negocio con ese teléfono, bloqueados para opt-out del webhook. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select c from Cliente c
            where c.telefonoE164 = :telefonoE164
            order by c.id asc
            """)
    List<Cliente> buscarPorTelefonoParaOptOut(@Param("telefonoE164") String telefonoE164);

    boolean existsByNegocioIdAndTelefonoE164(Long negocioId, String telefonoE164);

    long countByNegocioId(Long negocioId);

    List<Cliente> findByNegocioIdOrderByNombreAscIdAsc(Long negocioId, Pageable pageable);

    /** Todos los clientes del negocio ordenados por nombre (listas de fidelidad / backfill). */
    @Query("select c from Cliente c where c.negocio.id = :negocioId order by c.nombre asc, c.id asc")
    List<Cliente> listarTodosPorNegocio(@Param("negocioId") Long negocioId);

    /** Clientes con tarjeta_token o tarjeta_codigo pendientes (backfill idempotente). */
    @Query("select c from Cliente c where c.tarjetaToken is null or c.tarjetaCodigo is null order by c.id asc")
    List<Cliente> buscarSinCredencialesTarjeta();

    /** Tarjeta pública: cliente por token con su negocio cargado. */
    @Query("select c from Cliente c join fetch c.negocio where c.tarjetaToken = :token")
    Optional<Cliente> buscarPorTarjetaTokenConNegocio(@Param("token") String token);

    Optional<Cliente> findByTarjetaTokenAndNegocioId(String tarjetaToken, Long negocioId);

    Optional<Cliente> findByNegocioIdAndTarjetaCodigo(Long negocioId, String tarjetaCodigo);

    boolean existsByTarjetaToken(String tarjetaToken);

    boolean existsByNegocioIdAndTarjetaCodigo(Long negocioId, String tarjetaCodigo);

    /**
     * Bloquea la fila del cliente (SELECT ... FOR UPDATE) dentro de su negocio para serializar
     * ajustes, canjes, visitas y rotación de tarjeta. Debe llamarse dentro de una transacción.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Cliente c where c.id = :id and c.negocio.id = :negocioId")
    Optional<Cliente> buscarPorIdParaActualizar(@Param("id") Long id, @Param("negocioId") Long negocioId);

    /**
     * Busca clientes del negocio por nombre o teléfono (LIKE, sin distinguir mayúsculas).
     * Los comodines se escapan con {@code !} antes de armar el patrón.
     */
    @Query("""
            select c from Cliente c
            where c.negocio.id = :negocioId
              and (lower(c.nombre) like :patron escape '!'
                   or c.telefonoE164 like :patronDigitos escape '!')
            order by c.nombre asc, c.id asc
            """)
    List<Cliente> buscar(
            @Param("negocioId") Long negocioId,
            @Param("patron") String patron,
            @Param("patronDigitos") String patronDigitos,
            Pageable pageable);
}
