package pe.terandigital.barberia.model;

import java.time.Instant;
import java.util.Locale;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Usuario de la plataforma (dueño o barbero). Pertenece a un negocio y su correo es único dentro
 * de él. Si el rol es {@code BARBERO}, {@code barbero_id} es obligatorio y único; si es
 * {@code DUENO}, {@code barbero_id} es null. Nunca se serializa directamente: la API expone DTOs
 * sin el hash de la contraseña.
 */
@Entity
@Table(
        name = "usuario",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_usuario_negocio_correo", columnNames = {"negocio_id", "correo"}),
                @UniqueConstraint(name = "uk_usuario_barbero", columnNames = {"barbero_id"})
        })
public class Usuario {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "negocio_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_usuario_negocio"))
    private Negocio negocio;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(
            name = "barbero_id",
            unique = true,
            foreignKey = @ForeignKey(name = "fk_usuario_barbero"))
    private Barbero barbero;

    @Column(name = "correo", nullable = false, length = 254)
    private String correo;

    @Column(name = "contrasena_hash", nullable = false, length = 100)
    private String contrasenaHash;

    @Column(name = "nombre", nullable = false, length = 120)
    private String nombre;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "rol", nullable = false, length = 20)
    private RolUsuario rol = RolUsuario.DUENO;

    @Column(name = "activo", nullable = false)
    private boolean activo = true;

    @Column(name = "ultimo_acceso_en")
    private Instant ultimoAccesoEn;

    @Column(name = "creado_en", nullable = false, updatable = false)
    private Instant creadoEn;

    @Column(name = "actualizado_en", nullable = false)
    private Instant actualizadoEn;

    protected Usuario() {
        // Requerido por JPA.
    }

    public Usuario(Negocio negocio, String correo, String contrasenaHash, String nombre, RolUsuario rol) {
        this.negocio = negocio;
        this.correo = normalizarCorreo(correo);
        this.contrasenaHash = contrasenaHash;
        this.nombre = nombre;
        this.rol = rol == null ? RolUsuario.DUENO : rol;
        this.activo = true;
    }

    public static String normalizarCorreo(String correo) {
        return correo == null ? null : correo.trim().toLowerCase(Locale.ROOT);
    }

    @PrePersist
    void alCrear() {
        Instant ahora = Instant.now();
        if (this.creadoEn == null) {
            this.creadoEn = ahora;
        }
        this.actualizadoEn = ahora;
        this.correo = normalizarCorreo(this.correo);
    }

    @PreUpdate
    void alActualizar() {
        this.actualizadoEn = Instant.now();
        this.correo = normalizarCorreo(this.correo);
    }

    /** Un usuario BARBERO solo es válido si tiene un barbero del mismo negocio asignado. */
    public boolean esBarberoValido() {
        if (rol != RolUsuario.BARBERO) {
            return true;
        }
        return barbero != null
                && barbero.getNegocio() != null
                && negocio != null
                && barbero.getNegocio().getId().equals(negocio.getId());
    }

    /** Indica si el usuario y su barbero (si aplica) están habilitados para iniciar sesión. */
    public boolean puedeIniciarSesion() {
        if (!activo) {
            return false;
        }
        if (rol == RolUsuario.BARBERO) {
            return esBarberoValido() && barbero.isActivo();
        }
        return barbero == null;
    }

    public Long getId() {
        return id;
    }

    public Negocio getNegocio() {
        return negocio;
    }

    public void setNegocio(Negocio negocio) {
        this.negocio = negocio;
    }

    public Barbero getBarbero() {
        return barbero;
    }

    public void setBarbero(Barbero barbero) {
        this.barbero = barbero;
    }

    public String getCorreo() {
        return correo;
    }

    public void setCorreo(String correo) {
        this.correo = normalizarCorreo(correo);
    }

    public String getContrasenaHash() {
        return contrasenaHash;
    }

    public void setContrasenaHash(String contrasenaHash) {
        this.contrasenaHash = contrasenaHash;
    }

    public String getNombre() {
        return nombre;
    }

    public void setNombre(String nombre) {
        this.nombre = nombre;
    }

    public RolUsuario getRol() {
        return rol;
    }

    public void setRol(RolUsuario rol) {
        this.rol = rol;
    }

    public boolean isActivo() {
        return activo;
    }

    public void setActivo(boolean activo) {
        this.activo = activo;
    }

    public Instant getUltimoAccesoEn() {
        return ultimoAccesoEn;
    }

    public void setUltimoAccesoEn(Instant ultimoAccesoEn) {
        this.ultimoAccesoEn = ultimoAccesoEn;
    }

    public Instant getCreadoEn() {
        return creadoEn;
    }

    public Instant getActualizadoEn() {
        return actualizadoEn;
    }
}
