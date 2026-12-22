package pe.terandigital.barberia.model;

import java.time.Instant;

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
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Evento del historial de sellos. Es inmutable: nunca se edita ni se borra. El saldo de un
 * cliente es SUM(delta). {@code usuario} es el actor que otorgó el sello (dueño o barbero);
 * NULL representa al sistema/migración (backfill histórico). {@code citaId} es único (un solo
 * sello por cita) y {@code claveIdempotencia} es única (evita doble alta de visitas).
 */
@Entity
@Table(
        name = "evento_sello",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_evento_sello_cita", columnNames = {"cita_id"}),
                @UniqueConstraint(name = "uk_evento_sello_clave", columnNames = {"clave_idempotencia"})
        })
public class EventoSello {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "negocio_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_evento_sello_negocio"))
    private Negocio negocio;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "cliente_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_evento_sello_cliente"))
    private Cliente cliente;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cita_id", foreignKey = @ForeignKey(name = "fk_evento_sello_cita"))
    private Cita cita;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "tipo", nullable = false, length = 20)
    private TipoEventoSello tipo;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "delta", nullable = false)
    private Integer delta;

    @Column(name = "motivo", length = 200)
    private String motivo;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "servicio_id", foreignKey = @ForeignKey(name = "fk_evento_sello_servicio"))
    private Servicio servicio;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "barbero_id", foreignKey = @ForeignKey(name = "fk_evento_sello_barbero"))
    private Barbero barbero;

    /** Actor que selló (dueño o barbero). NULL = sistema/migración (backfill histórico). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "usuario_id", foreignKey = @ForeignKey(name = "fk_evento_sello_usuario"))
    private Usuario usuario;

    @Column(name = "clave_idempotencia", length = 64)
    private String claveIdempotencia;

    @Column(name = "creado_en", nullable = false, updatable = false)
    private Instant creadoEn;


    protected EventoSello() {
        // Requerido por JPA.
    }

    public EventoSello(
            Negocio negocio,
            Cliente cliente,
            Cita cita,
            TipoEventoSello tipo,
            int delta,
            String motivo,
            Servicio servicio,
            Barbero barbero,
            Usuario usuario,
            String claveIdempotencia,
            Instant creadoEn) {
        this.negocio = negocio;
        this.cliente = cliente;
        this.cita = cita;
        this.tipo = tipo;
        this.delta = delta;
        this.motivo = motivo;
        this.servicio = servicio;
        this.barbero = barbero;
        this.usuario = usuario;
        this.claveIdempotencia = claveIdempotencia;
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

    public Cliente getCliente() {
        return cliente;
    }

    public Cita getCita() {
        return cita;
    }

    public TipoEventoSello getTipo() {
        return tipo;
    }

    public Integer getDelta() {
        return delta;
    }

    public String getMotivo() {
        return motivo;
    }

    public Servicio getServicio() {
        return servicio;
    }

    public Barbero getBarbero() {
        return barbero;
    }

    public Usuario getUsuario() {
        return usuario;
    }

    public String getClaveIdempotencia() {
        return claveIdempotencia;
    }

    public Instant getCreadoEn() {
        return creadoEn;
    }
}
