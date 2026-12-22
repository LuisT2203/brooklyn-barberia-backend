package pe.terandigital.barberia.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Servicio que ofrece el negocio (corte, barba, etc.). El nombre es único dentro del negocio.
 * Los barberos habilitados se guardan en la tabla puente {@code servicio_barbero}.
 */
@Entity
@Table(
        name = "servicio",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_servicio_negocio_nombre",
                columnNames = {"negocio_id", "nombre"}))
public class Servicio {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "negocio_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_servicio_negocio"))
    private Negocio negocio;

    @Column(name = "nombre", nullable = false, length = 120)
    private String nombre;

    @Column(name = "descripcion", length = 500)
    private String descripcion;

    @Column(name = "precio", nullable = false, precision = 10, scale = 2)
    private BigDecimal precio;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "duracion_min", nullable = false)
    private Integer duracionMin;

    @Column(name = "categoria", length = 60)
    private String categoria;

    @Column(name = "imagen_url", length = 255)
    private String imagenUrl;

    @Column(name = "activo", nullable = false)
    private boolean activo = true;

    @Column(name = "orden", nullable = false)
    private int orden = 0;

    @Column(name = "creado_en", nullable = false, updatable = false)
    private Instant creadoEn;

    @Column(name = "actualizado_en", nullable = false)
    private Instant actualizadoEn;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
            name = "servicio_barbero",
            joinColumns = @JoinColumn(
                    name = "servicio_id",
                    foreignKey = @ForeignKey(name = "fk_servicio_barbero_servicio")),
            inverseJoinColumns = @JoinColumn(
                    name = "barbero_id",
                    foreignKey = @ForeignKey(name = "fk_servicio_barbero_barbero")))
    private Set<Barbero> barberos = new LinkedHashSet<>();

    protected Servicio() {
        // Requerido por JPA.
    }

    public Servicio(
            Negocio negocio,
            String nombre,
            String descripcion,
            BigDecimal precio,
            Integer duracionMin,
            String categoria,
            String imagenUrl,
            boolean activo,
            int orden) {
        this.negocio = negocio;
        this.nombre = nombre;
        this.descripcion = descripcion;
        this.precio = precio;
        this.duracionMin = duracionMin;
        this.categoria = categoria;
        this.imagenUrl = imagenUrl;
        this.activo = activo;
        this.orden = orden;
    }

    @PrePersist
    void alCrear() {
        Instant ahora = Instant.now();
        if (this.creadoEn == null) {
            this.creadoEn = ahora;
        }
        this.actualizadoEn = ahora;
    }

    @PreUpdate
    void alActualizar() {
        this.actualizadoEn = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public Negocio getNegocio() {
        return negocio;
    }

    public String getNombre() {
        return nombre;
    }

    public void setNombre(String nombre) {
        this.nombre = nombre;
    }

    public String getDescripcion() {
        return descripcion;
    }

    public void setDescripcion(String descripcion) {
        this.descripcion = descripcion;
    }

    public BigDecimal getPrecio() {
        return precio;
    }

    public void setPrecio(BigDecimal precio) {
        this.precio = precio;
    }

    public Integer getDuracionMin() {
        return duracionMin;
    }

    public void setDuracionMin(Integer duracionMin) {
        this.duracionMin = duracionMin;
    }

    public String getCategoria() {
        return categoria;
    }

    public void setCategoria(String categoria) {
        this.categoria = categoria;
    }

    public String getImagenUrl() {
        return imagenUrl;
    }

    public void setImagenUrl(String imagenUrl) {
        this.imagenUrl = imagenUrl;
    }

    public boolean isActivo() {
        return activo;
    }

    public void setActivo(boolean activo) {
        this.activo = activo;
    }

    public int getOrden() {
        return orden;
    }

    public void setOrden(int orden) {
        this.orden = orden;
    }

    public Instant getCreadoEn() {
        return creadoEn;
    }

    public Instant getActualizadoEn() {
        return actualizadoEn;
    }

    public Set<Barbero> getBarberos() {
        return barberos;
    }
}
