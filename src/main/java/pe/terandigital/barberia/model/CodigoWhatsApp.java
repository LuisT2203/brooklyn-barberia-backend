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
 * Código OTP de WhatsApp enviado a un teléfono para un propósito (hoy solo
 * {@code VERIFICAR_TELEFONO}). Nunca guarda el código en texto plano: solo el HMAC-SHA256
 * hexadecimal con el pepper del entorno. {@code consumido_en} marca tanto el uso exitoso como
 * la invalidación por reenvío, vencimiento o intentos agotados. Un teléfono puede tener como
 * máximo un código activo por propósito.
 */
@Entity
@Table(name = "codigo_whatsapp")
public class CodigoWhatsApp {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "negocio_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_codigo_whatsapp_negocio"))
    private Negocio negocio;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cliente_id", foreignKey = @ForeignKey(name = "fk_codigo_whatsapp_cliente"))
    private Cliente cliente;

    @Column(name = "telefono_e164", nullable = false, length = 20)
    private String telefonoE164;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "proposito", nullable = false, length = 30)
    private PropositoCodigoWhatsApp proposito;

    /** HMAC-SHA256 hexadecimal (64 caracteres) del código con el pepper del entorno. */
    @Column(name = "codigo_hash", nullable = false, length = 64)
    private String codigoHash;

    @Column(name = "expira_en", nullable = false)
    private Instant expiraEn;

    @Column(name = "intentos", nullable = false)
    private int intentos;

    @Column(name = "max_intentos", nullable = false)
    private int maxIntentos;

    @Column(name = "consumido_en")
    private Instant consumidoEn;

    /** Momento del último envío exitoso por el proveedor; null si nunca se pudo enviar. */
    @Column(name = "ultimo_envio_en")
    private Instant ultimoEnvioEn;

    @Column(name = "creado_en", nullable = false, updatable = false)
    private Instant creadoEn;

    protected CodigoWhatsApp() {
        // Requerido por JPA.
    }

    public CodigoWhatsApp(
            Negocio negocio,
            Cliente cliente,
            String telefonoE164,
            PropositoCodigoWhatsApp proposito,
            String codigoHash,
            Instant expiraEn,
            int maxIntentos,
            Instant creadoEn) {
        this.negocio = negocio;
        this.cliente = cliente;
        this.telefonoE164 = telefonoE164;
        this.proposito = proposito;
        this.codigoHash = codigoHash;
        this.expiraEn = expiraEn;
        this.maxIntentos = maxIntentos;
        this.intentos = 0;
        this.creadoEn = creadoEn;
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

    public String getTelefonoE164() {
        return telefonoE164;
    }

    public PropositoCodigoWhatsApp getProposito() {
        return proposito;
    }

    public String getCodigoHash() {
        return codigoHash;
    }

    public Instant getExpiraEn() {
        return expiraEn;
    }

    public int getIntentos() {
        return intentos;
    }

    public void setIntentos(int intentos) {
        this.intentos = intentos;
    }

    public int getMaxIntentos() {
        return maxIntentos;
    }

    public Instant getConsumidoEn() {
        return consumidoEn;
    }

    public void marcarConsumido(Instant ahora) {
        if (this.consumidoEn == null) {
            this.consumidoEn = ahora;
        }
    }

    public boolean estaConsumido() {
        return consumidoEn != null;
    }

    public Instant getUltimoEnvioEn() {
        return ultimoEnvioEn;
    }

    public void setUltimoEnvioEn(Instant ultimoEnvioEn) {
        this.ultimoEnvioEn = ultimoEnvioEn;
    }

    public Instant getCreadoEn() {
        return creadoEn;
    }
}
