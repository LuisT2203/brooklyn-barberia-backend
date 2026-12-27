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
 * Cliente del negocio identificado por su celular peruano en formato E.164 (+51XXXXXXXXX).
 * Es único por negocio (RN-01). No se borra: se bloquea. La tarjeta y los campos de WhatsApp
 * llegan en tajadas posteriores.
 */
@Entity
@Table(
        name = "cliente",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_cliente_negocio_telefono",
                        columnNames = {"negocio_id", "telefono_e164"}),
                @UniqueConstraint(
                        name = "uk_cliente_tarjeta_codigo",
                        columnNames = {"negocio_id", "tarjeta_codigo"})
        })
public class Cliente {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "negocio_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_cliente_negocio"))
    private Negocio negocio;

    @Column(name = "telefono_e164", nullable = false, length = 20)
    private String telefonoE164;

    @Column(name = "nombre", nullable = false, length = 120)
    private String nombre;

    @Column(name = "notas", columnDefinition = "TEXT")
    private String notas;

    @Column(name = "bloqueado_en")
    private Instant bloqueadoEn;

    /** Momento en que el cliente aceptó el tratamiento de sus datos (Ley 29733). */
    @Column(name = "acepta_datos_en")
    private Instant aceptaDatosEn;

    /** Momento en que el cliente verificó su teléfono con el código OTP de WhatsApp. */
    @Column(name = "telefono_verificado_en")
    private Instant telefonoVerificadoEn;

    /** Momento en que el cliente pidió no recibir más mensajes por WhatsApp (opt-out). */
    @Column(name = "opt_out_mensajes_en")
    private Instant optOutMensajesEn;

    /** Token aleatorio del link personal de la tarjeta (32 bytes base64url sin padding = 43 chars). */
    @Column(name = "tarjeta_token", length = 43, unique = true, columnDefinition = "CHAR(43)")
    private String tarjetaToken;

    /** Código corto para que el staff busque la tarjeta sin escanear (6 chars sin ambiguos). */
    @Column(name = "tarjeta_codigo", length = 6, columnDefinition = "CHAR(6)")
    private String tarjetaCodigo;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "no_show_total", nullable = false)
    private Integer noShowTotal = 0;

    @Column(name = "ultimo_no_show_en")
    private Instant ultimoNoShowEn;

    @Column(name = "creado_en", nullable = false, updatable = false)
    private Instant creadoEn;

    @Column(name = "actualizado_en", nullable = false)
    private Instant actualizadoEn;

    protected Cliente() {
        // Requerido por JPA.
    }

    public Cliente(Negocio negocio, String telefonoE164, String nombre, String notas) {
        this.negocio = negocio;
        this.telefonoE164 = telefonoE164;
        this.nombre = nombre;
        this.notas = notas;
        this.noShowTotal = 0;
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
        if (this.noShowTotal == null) {
            this.noShowTotal = 0;
        }
    }

    @PreUpdate
    void alActualizar() {
        if (this.actualizadoEn == null) {
            this.actualizadoEn = Instant.now();
        }
    }

    public void bloquear(Instant ahora) {
        this.bloqueadoEn = ahora;
        this.actualizadoEn = ahora;
    }

    public void desbloquear(Instant ahora) {
        this.bloqueadoEn = null;
        this.actualizadoEn = ahora;
    }

    public void registrarNoShow(Instant ahora) {
        this.noShowTotal = (this.noShowTotal == null ? 0 : this.noShowTotal) + 1;
        this.ultimoNoShowEn = ahora;
        this.actualizadoEn = ahora;
    }

    public boolean estaBloqueado() {
        return this.bloqueadoEn != null;
    }

    public Long getId() {
        return id;
    }

    public Negocio getNegocio() {
        return negocio;
    }

    public String getTelefonoE164() {
        return telefonoE164;
    }

    public String getNombre() {
        return nombre;
    }

    public void setNombre(String nombre) {
        this.nombre = nombre;
    }

    public String getNotas() {
        return notas;
    }

    public void setNotas(String notas) {
        this.notas = notas;
    }

    public Instant getBloqueadoEn() {
        return bloqueadoEn;
    }

    public Instant getAceptaDatosEn() {
        return aceptaDatosEn;
    }

    public void setAceptaDatosEn(Instant aceptaDatosEn) {
        this.aceptaDatosEn = aceptaDatosEn;
    }

    public Instant getTelefonoVerificadoEn() {
        return telefonoVerificadoEn;
    }

    public boolean estaTelefonoVerificado() {
        return telefonoVerificadoEn != null;
    }

    /** Registra la verificación solo si todavía no estaba verificada; conserva la fecha original. */
    public void marcarTelefonoVerificado(Instant ahora) {
        if (this.telefonoVerificadoEn == null) {
            this.telefonoVerificadoEn = ahora;
            this.actualizadoEn = ahora;
        }
    }

    public Instant getOptOutMensajesEn() {
        return optOutMensajesEn;
    }

    public boolean estaOptOutMensajes() {
        return optOutMensajesEn != null;
    }

    /** Registra la baja de mensajes de WhatsApp una sola vez; conserva la fecha original. */
    public void marcarOptOutMensajes(Instant ahora) {
        if (this.optOutMensajesEn == null) {
            this.optOutMensajesEn = ahora;
            this.actualizadoEn = ahora;
        }
    }

    public String getTarjetaToken() {
        return tarjetaToken;
    }

    public String getTarjetaCodigo() {
        return tarjetaCodigo;
    }

    /** Asigna el par de credenciales de la tarjeta (token largo + código corto). */
    public void setCredencialesTarjeta(String tarjetaToken, String tarjetaCodigo, Instant ahora) {
        this.tarjetaToken = tarjetaToken;
        this.tarjetaCodigo = tarjetaCodigo;
        this.actualizadoEn = ahora;
    }

    /** Variante sin fecha explícita: conserva la fecha de actualización actual. */
    public void setCredencialesTarjeta(String tarjetaToken, String tarjetaCodigo) {
        this.tarjetaToken = tarjetaToken;
        this.tarjetaCodigo = tarjetaCodigo;
    }

    /** Registra el consentimiento solo si todavía no estaba guardado; no pisa la fecha original. */
    public void registrarConsentimientoSiFalta(Instant ahora) {
        if (this.aceptaDatosEn == null) {
            this.aceptaDatosEn = ahora;
            this.actualizadoEn = ahora;
        }
    }

    public Integer getNoShowTotal() {
        return noShowTotal;
    }

    public Instant getUltimoNoShowEn() {
        return ultimoNoShowEn;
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
