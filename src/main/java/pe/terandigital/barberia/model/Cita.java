package pe.terandigital.barberia.model;

import java.math.BigDecimal;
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
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Cita de un cliente con un barbero para un servicio. Guarda snapshots del servicio
 * (nombre, precio y duración, RN-11) y trabaja en UTC; la API expone y recibe fecha-hora
 * local del negocio. Estados activos para solape: PENDIENTE, CONFIRMADA y EN_ATENCION.
 */
@Entity
@Table(name = "cita")
public class Cita {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "negocio_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_cita_negocio"))
    private Negocio negocio;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "cliente_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_cita_cliente"))
    private Cliente cliente;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "barbero_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_cita_barbero"))
    private Barbero barbero;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "servicio_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_cita_servicio"))
    private Servicio servicio;

    @Column(name = "inicio", nullable = false)
    private Instant inicio;

    @Column(name = "fin", nullable = false)
    private Instant fin;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "estado", nullable = false, length = 20)
    private EstadoCita estado;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "origen", nullable = false, length = 20)
    private OrigenCita origen;

    /** Token público de gestión (32 bytes base64url sin padding = 43 chars). NULL en citas manuales. */
    @Column(name = "gestion_token", length = 43, unique = true, columnDefinition = "CHAR(43)")
    private String gestionToken;

    /** Vencimiento de la retención de una reserva PENDIENTE (UTC). NULL si no aplica. */
    @Column(name = "retencion_hasta")
    private Instant retencionHasta;

    @Column(name = "servicio_nombre", nullable = false, length = 120)
    private String servicioNombre;

    @Column(name = "precio", nullable = false, precision = 10, scale = 2)
    private BigDecimal precio;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "duracion_min", nullable = false)
    private Integer duracionMin;

    @Column(name = "aviso_no_llega_en")
    private Instant avisoNoLlegaEn;

    @Column(name = "inicio_atencion_en")
    private Instant inicioAtencionEn;

    @Column(name = "completado_en")
    private Instant completadoEn;

    @Column(name = "no_show_en")
    private Instant noShowEn;

    @Column(name = "cancelada_en")
    private Instant canceladaEn;

    @Column(name = "motivo_cancelacion", length = 200)
    private String motivoCancelacion;

    @Column(name = "creado_en", nullable = false, updatable = false)
    private Instant creadoEn;

    @Column(name = "actualizado_en", nullable = false)
    private Instant actualizadoEn;

    protected Cita() {
        // Requerido por JPA.
    }

    public Cita(
            Negocio negocio,
            Cliente cliente,
            Barbero barbero,
            Servicio servicio,
            Instant inicio,
            Instant fin,
            EstadoCita estado,
            OrigenCita origen,
            String servicioNombre,
            BigDecimal precio,
            int duracionMin,
            Instant creadoEn) {
        this.negocio = negocio;
        this.cliente = cliente;
        this.barbero = barbero;
        this.servicio = servicio;
        this.inicio = inicio;
        this.fin = fin;
        this.estado = estado;
        this.origen = origen;
        this.servicioNombre = servicioNombre;
        this.precio = precio;
        this.duracionMin = duracionMin;
        this.creadoEn = creadoEn;
        this.actualizadoEn = creadoEn;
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

    public Cliente getCliente() {
        return cliente;
    }

    public Barbero getBarbero() {
        return barbero;
    }

    public Servicio getServicio() {
        return servicio;
    }

    public Instant getInicio() {
        return inicio;
    }

    public void setInicio(Instant inicio) {
        this.inicio = inicio;
    }

    public Instant getFin() {
        return fin;
    }

    public void setFin(Instant fin) {
        this.fin = fin;
    }

    public EstadoCita getEstado() {
        return estado;
    }

    public void setEstado(EstadoCita estado) {
        this.estado = estado;
    }

    public OrigenCita getOrigen() {
        return origen;
    }

    public String getGestionToken() {
        return gestionToken;
    }

    public void setGestionToken(String gestionToken) {
        this.gestionToken = gestionToken;
    }

    public Instant getRetencionHasta() {
        return retencionHasta;
    }

    public void setRetencionHasta(Instant retencionHasta) {
        this.retencionHasta = retencionHasta;
    }

    public String getServicioNombre() {
        return servicioNombre;
    }

    public BigDecimal getPrecio() {
        return precio;
    }

    public Integer getDuracionMin() {
        return duracionMin;
    }

    public Instant getAvisoNoLlegaEn() {
        return avisoNoLlegaEn;
    }

    public void setAvisoNoLlegaEn(Instant avisoNoLlegaEn) {
        this.avisoNoLlegaEn = avisoNoLlegaEn;
    }

    public Instant getInicioAtencionEn() {
        return inicioAtencionEn;
    }

    public void setInicioAtencionEn(Instant inicioAtencionEn) {
        this.inicioAtencionEn = inicioAtencionEn;
    }

    public Instant getCompletadoEn() {
        return completadoEn;
    }

    public void setCompletadoEn(Instant completadoEn) {
        this.completadoEn = completadoEn;
    }

    public Instant getNoShowEn() {
        return noShowEn;
    }

    public void setNoShowEn(Instant noShowEn) {
        this.noShowEn = noShowEn;
    }

    public Instant getCanceladaEn() {
        return canceladaEn;
    }

    public void setCanceladaEn(Instant canceladaEn) {
        this.canceladaEn = canceladaEn;
    }

    public String getMotivoCancelacion() {
        return motivoCancelacion;
    }

    public void setMotivoCancelacion(String motivoCancelacion) {
        this.motivoCancelacion = motivoCancelacion;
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
