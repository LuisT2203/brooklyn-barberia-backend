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
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Registro de auditoría de acciones sensibles (citas, clientes, etc.). Se escribe en la misma
 * transacción que la acción. {@code usuario} null representa acciones del sistema.
 * {@code datos_json} guarda un JSON breve sin contraseñas.
 */
@Entity
@Table(name = "auditoria")
public class Auditoria {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "negocio_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_auditoria_negocio"))
    private Negocio negocio;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "usuario_id", foreignKey = @ForeignKey(name = "fk_auditoria_usuario"))
    private Usuario usuario;

    @Column(name = "accion", nullable = false, length = 80)
    private String accion;

    @Column(name = "entidad", nullable = false, length = 40)
    private String entidad;

    @Column(name = "entidad_id")
    private Long entidadId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "datos_json", columnDefinition = "json")
    private String datosJson;

    @Column(name = "creado_en", nullable = false, updatable = false)
    private Instant creadoEn;

    protected Auditoria() {
        // Requerido por JPA.
    }

    public Auditoria(
            Negocio negocio,
            Usuario usuario,
            String accion,
            String entidad,
            Long entidadId,
            String datosJson,
            Instant creadoEn) {
        this.negocio = negocio;
        this.usuario = usuario;
        this.accion = accion;
        this.entidad = entidad;
        this.entidadId = entidadId;
        this.datosJson = datosJson;
        this.creadoEn = creadoEn;
    }

    @PrePersist
    void alCrear() {
        if (this.creadoEn == null) {
            this.creadoEn = Instant.now();
        }
    }

    public Long getId() {
        return id;
    }

    public Negocio getNegocio() {
        return negocio;
    }

    public Usuario getUsuario() {
        return usuario;
    }

    public String getAccion() {
        return accion;
    }

    public String getEntidad() {
        return entidad;
    }

    public Long getEntidadId() {
        return entidadId;
    }

    public String getDatosJson() {
        return datosJson;
    }

    public Instant getCreadoEn() {
        return creadoEn;
    }
}
