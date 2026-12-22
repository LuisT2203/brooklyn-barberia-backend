package pe.terandigital.barberia.model;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Configuración de la tarjeta de fidelidad (una por negocio): nombre de la tarjeta, sellos
 * requeridos (2–20), texto del premio y si el programa está activo. Cambiar sellos_requeridos
 * no recalcula el historial: el saldo siempre es SUM(delta) de evento_sello.
 */
@Entity
@Table(
        name = "tarjeta_fidelidad",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_tarjeta_fidelidad_negocio",
                columnNames = {"negocio_id"}))
public class TarjetaFidelidad {

    public static final String NOMBRE_POR_DEFECTO = "Tarjeta de fidelidad";
    public static final String PREMIO_POR_DEFECTO = "Corte gratis";
    public static final int SELLOS_POR_DEFECTO = 10;
    public static final int SELLOS_MIN = 2;
    public static final int SELLOS_MAX = 20;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "negocio_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_tarjeta_fidelidad_negocio"))
    private Negocio negocio;

    @Column(name = "nombre", nullable = false, length = 120)
    private String nombre;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "sellos_requeridos", nullable = false)
    private Integer sellosRequeridos = SELLOS_POR_DEFECTO;

    @Column(name = "premio", nullable = false, length = 160)
    private String premio;

    @Column(name = "activa", nullable = false)
    private boolean activa = true;

    @Column(name = "creado_en", nullable = false, updatable = false)
    private Instant creadoEn;

    @Column(name = "actualizado_en", nullable = false)
    private Instant actualizadoEn;

    protected TarjetaFidelidad() {
        // Requerido por JPA.
    }

    public TarjetaFidelidad(Negocio negocio, String nombre, int sellosRequeridos, String premio, boolean activa, Instant ahora) {
        this.negocio = negocio;
        this.nombre = nombre;
        this.sellosRequeridos = sellosRequeridos;
        this.premio = premio;
        this.activa = activa;
        this.creadoEn = ahora;
        this.actualizadoEn = ahora;
    }

    @PrePersist
    void alCrear() {
        Instant ahora = Instant.now();
        if (this.creadoEn == null) {
            this.creadoEn = ahora;
        }
        if (this.actualizadoEn == null) {
            this.actualizadoEn = ahora;
        }
    }

    @PreUpdate
    void alActualizar() {
        if (this.actualizadoEn == null) {
            this.actualizadoEn = Instant.now();
        }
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

    public int getSellosRequeridos() {
        return sellosRequeridos == null ? SELLOS_POR_DEFECTO : sellosRequeridos;
    }

    public void setSellosRequeridos(int sellosRequeridos) {
        this.sellosRequeridos = sellosRequeridos;
    }

    public String getPremio() {
        return premio;
    }

    public void setPremio(String premio) {
        this.premio = premio;
    }

    public boolean isActiva() {
        return activa;
    }

    public void setActiva(boolean activa) {
        this.activa = activa;
    }

    public Instant getCreadoEn() {
        return creadoEn;
    }

    public Instant getActualizadoEn() {
        return actualizadoEn;
    }

    public void setActualizadoEn(Instant actualizadoEn) {
        this.actualizadoEn = actualizadoEn;
    }
}
