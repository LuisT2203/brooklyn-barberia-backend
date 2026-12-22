package pe.terandigital.barberia.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import pe.terandigital.barberia.model.RolUsuario;
import pe.terandigital.barberia.model.Usuario;
public interface UsuarioRepository extends JpaRepository<Usuario, Long> {

    /**
     * Busca por correo normalizado (minúsculas) sin filtrar por negocio.
     * En la v1 el login no conoce el negocio; si hubiera más de un resultado,
     * el servicio de autenticación falla cerrado.
     */
    @Query("select u from Usuario u join fetch u.negocio left join fetch u.barbero where u.correo = :correo")
    List<Usuario> findByCorreoConNegocio(@Param("correo") String correo);

    @Query("select u from Usuario u join fetch u.negocio left join fetch u.barbero where u.id = :id")
    Optional<Usuario> findByIdConNegocio(@Param("id") Long id);

    boolean existsByNegocioIdAndCorreo(Long negocioId, String correo);

    Optional<Usuario> findByNegocioIdAndCorreo(Long negocioId, String correo);

    @Query("select u from Usuario u join fetch u.barbero where u.barbero.id = :barberoId")
    Optional<Usuario> findByBarberoId(@Param("barberoId") Long barberoId);

    boolean existsByBarberoId(Long barberoId);

    List<Usuario> findByNegocioIdAndRol(Long negocioId, RolUsuario rol);
}
