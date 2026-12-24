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

/**
 * Pantalla TV simple por negocio (una fila por negocio, demo): nombre visible, hash SHA-256 del
 * token del enlace de TV (el token plano nunca se guarda), URL de YouTube validada y
 * canonicalizada, y si la pantalla está activa. Sin código de emparejamiento, sin heartbeat y sin
 * SSE; el enlace se genera/rota desde el panel.
 */
@Entity
@Table(name = "pantalla")
public class Pantalla {

    public static final String NOMBRE_POR_DEFECTO = "TV local";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "negocio_id",
            nullable = false,
            unique = true,
            foreignKey = @ForeignKey(name = "fk_pantalla_negocio"))
    private Negocio negocio;

    @Column(name = "nombre", nullable = false, length = 80)
    private String nombre = NOMBRE_POR_DEFECTO;

    /** SHA-256 hex (64 caracteres) del token del enlace; nunca el token plano. */
    @Column(name = "token_hash", length = 64, unique = true, columnDefinition = "CHAR(64)")
    private String tokenHash;

    /** SHA-256 del token de una solicitud de vinculacion pendiente (lo guarda la TV). */
    @Column(name = "vinculacion_solicitud_hash", length = 64, unique = true, columnDefinition = "CHAR(64)")
    private String vinculacionSolicitudHash;

    /** SHA-256 del codigo de 6 digitos que muestra la TV; se limpia al aprobar. */
    @Column(name = "vinculacion_codigo_hash", length = 64, unique = true, columnDefinition = "CHAR(64)")
    private String vinculacionCodigoHash;

    /** Vencimiento de la solicitud de vinculacion (UTC); 10 minutos desde que la TV la pide. */
    @Column(name = "vinculacion_expira_en")
    private Instant vinculacionExpiraEn;

    /** Momento en que el dueno aprobo la vinculacion; queda para que la TV recoja el estado. */
    @Column(name = "vinculacion_aprobada_en")
    private Instant vinculacionAprobadaEn;

    /** URL canónica de YouTube (video o playlist) o null si no hay contenido. */
    @Column(name = "youtube_url", length = 500)
    private String youtubeUrl;

    @Column(name = "activa", nullable = false)
    private boolean activa = true;

    /** Modo TV ligero: sin YouTube automatico, sin animaciones ni efectos pesados. */
    @Column(name = "modo_ligero", nullable = false)
    private boolean modoLigero = false;

    @Column(name = "creado_en", nullable = false, updatable = false)
    private Instant creadoEn;

    @Column(name = "actualizado_en", nullable = false)
    private Instant actualizadoEn;

    protected Pantalla() {
        // Requerido por JPA.
    }

    public Pantalla(Negocio negocio) {
        this.negocio = negocio;
        this.nombre = NOMBRE_POR_DEFECTO;
        this.activa = true;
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

    public String getTokenHash() {
        return tokenHash;
    }

    public void setTokenHash(String tokenHash) {
        this.tokenHash = tokenHash;
    }

    public String getVinculacionSolicitudHash() {
        return vinculacionSolicitudHash;
    }

    public void setVinculacionSolicitudHash(String vinculacionSolicitudHash) {
        this.vinculacionSolicitudHash = vinculacionSolicitudHash;
    }

    public String getVinculacionCodigoHash() {
        return vinculacionCodigoHash;
    }

    public void setVinculacionCodigoHash(String vinculacionCodigoHash) {
        this.vinculacionCodigoHash = vinculacionCodigoHash;
    }

    public Instant getVinculacionExpiraEn() {
        return vinculacionExpiraEn;
    }

    public void setVinculacionExpiraEn(Instant vinculacionExpiraEn) {
        this.vinculacionExpiraEn = vinculacionExpiraEn;
    }

    public Instant getVinculacionAprobadaEn() {
        return vinculacionAprobadaEn;
    }

    public void setVinculacionAprobadaEn(Instant vinculacionAprobadaEn) {
        this.vinculacionAprobadaEn = vinculacionAprobadaEn;
    }

    public String getYoutubeUrl() {
        return youtubeUrl;
    }

    public void setYoutubeUrl(String youtubeUrl) {
        this.youtubeUrl = youtubeUrl;
    }

    public boolean isActiva() {
        return activa;
    }

    public void setActiva(boolean activa) {
        this.activa = activa;
    }

    public boolean isModoLigero() {
        return modoLigero;
    }

    public void setModoLigero(boolean modoLigero) {
        this.modoLigero = modoLigero;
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
