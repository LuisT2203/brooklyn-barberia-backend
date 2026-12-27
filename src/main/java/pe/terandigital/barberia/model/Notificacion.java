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
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Outbox de avisos de WhatsApp (confirmación y recordatorios). {@code datos_json} guarda las
 * variables de plantilla congeladas al programar (sin códigos OTP ni secretos):
 * {@code {"parametrosCuerpo":[...],"parametroBotonUrl":"<gestionToken>"}}.
 */
@Entity
@Table(name = "notificacion")
public class Notificacion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "negocio_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_notificacion_negocio"))
    private Negocio negocio;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cita_id", foreignKey = @ForeignKey(name = "fk_notificacion_cita"))
    private Cita cita;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "cliente_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_notificacion_cliente"))
    private Cliente cliente;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "tipo", nullable = false, length = 30)
    private TipoNotificacion tipo;

    @Column(name = "plantilla", nullable = false, length = 80)
    private String plantilla;

    @Column(name = "idioma", nullable = false, length = 10)
    private String idioma;

    @Column(name = "telefono_e164", nullable = false, length = 20)
    private String telefonoE164;

    @Column(name = "datos_json", nullable = false, columnDefinition = "TEXT")
    private String datosJson;

    @Column(name = "programado_para", nullable = false)
    private Instant programadoPara;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "estado", nullable = false, length = 20)
    private EstadoNotificacion estado;

    @Column(name = "intentos", nullable = false)
    private int intentos;

    @Column(name = "proveedor", nullable = false, length = 20)
    private String proveedor;

    @Column(name = "proveedor_message_id", length = 100)
    private String proveedorMessageId;

    @Column(name = "wamid", length = 100)
    private String wamid;

    @Column(name = "enviado_en")
    private Instant enviadoEn;

    @Column(name = "error", length = 500)
    private String error;

    @Column(name = "idempotency_key", nullable = false, length = 120, unique = true)
    private String idempotencyKey;

    @Column(name = "creado_en", nullable = false, updatable = false)
    private Instant creadoEn;

    @Column(name = "actualizado_en", nullable = false)
    private Instant actualizadoEn;

    protected Notificacion() {
        // Requerido por JPA.
    }

    public Notificacion(
            Negocio negocio,
            Cita cita,
            Cliente cliente,
            TipoNotificacion tipo,
            String plantilla,
            String idioma,
            String telefonoE164,
            String datosJson,
            Instant programadoPara,
            EstadoNotificacion estado,
            String proveedor,
            String idempotencyKey,
            Instant ahora) {
        this.negocio = negocio;
        this.cita = cita;
        this.cliente = cliente;
        this.tipo = tipo;
        this.plantilla = plantilla;
        this.idioma = idioma;
        this.telefonoE164 = telefonoE164;
        this.datosJson = datosJson;
        this.programadoPara = programadoPara;
        this.estado = estado;
        this.intentos = 0;
        this.proveedor = proveedor;
        this.idempotencyKey = idempotencyKey;
        this.creadoEn = ahora;
        this.actualizadoEn = ahora;
    }

    /** Reactiva una notificación cancelada con los datos y horario nuevos. */
    public void reactivar(
            String plantilla,
            String idioma,
            String telefonoE164,
            String datosJson,
            Instant programadoPara,
            String proveedor,
            Instant ahora) {
        this.plantilla = plantilla;
        this.idioma = idioma;
        this.telefonoE164 = telefonoE164;
        this.datosJson = datosJson;
        this.programadoPara = programadoPara;
        this.proveedor = proveedor;
        this.estado = EstadoNotificacion.PENDIENTE;
        this.intentos = 0;
        this.error = null;
        this.proveedorMessageId = null;
        this.wamid = null;
        this.enviadoEn = null;
        this.actualizadoEn = ahora;
    }

    public void actualizarProgramacion(String datosJson, Instant programadoPara, Instant ahora) {
        this.datosJson = datosJson;
        this.programadoPara = programadoPara;
        this.actualizadoEn = ahora;
    }

    public Long getId() {
        return id;
    }

    public Negocio getNegocio() {
        return negocio;
    }

    public Cita getCita() {
        return cita;
    }

    public Cliente getCliente() {
        return cliente;
    }

    public TipoNotificacion getTipo() {
        return tipo;
    }

    public String getPlantilla() {
        return plantilla;
    }

    public String getIdioma() {
        return idioma;
    }

    public String getTelefonoE164() {
        return telefonoE164;
    }

    public String getDatosJson() {
        return datosJson;
    }

    public Instant getProgramadoPara() {
        return programadoPara;
    }

    public void setProgramadoPara(Instant programadoPara) {
        this.programadoPara = programadoPara;
    }

    public EstadoNotificacion getEstado() {
        return estado;
    }

    public void setEstado(EstadoNotificacion estado) {
        this.estado = estado;
    }

    public int getIntentos() {
        return intentos;
    }

    public void setIntentos(int intentos) {
        this.intentos = intentos;
    }

    public String getProveedor() {
        return proveedor;
    }

    public String getProveedorMessageId() {
        return proveedorMessageId;
    }

    public void setProveedorMessageId(String proveedorMessageId) {
        this.proveedorMessageId = proveedorMessageId;
    }

    public String getWamid() {
        return wamid;
    }

    public void setWamid(String wamid) {
        this.wamid = wamid;
    }

    public Instant getEnviadoEn() {
        return enviadoEn;
    }

    public void setEnviadoEn(Instant enviadoEn) {
        this.enviadoEn = enviadoEn;
    }

    public String getError() {
        return error;
    }

    public void setError(String error) {
        this.error = error;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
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
