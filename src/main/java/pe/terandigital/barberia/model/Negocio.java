package pe.terandigital.barberia.model;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Negocio (barbería). Una fila por negocio; el slug forma parte de la URL pública /b/{slug}.
 * Las fechas se guardan en UTC. Los parámetros de agenda tienen defaults en Java y en la base
 * para que cualquier negocio nuevo nazca con una configuración válida.
 */
@Entity
@Table(name = "negocio")
public class Negocio {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "slug", nullable = false, unique = true, length = 60)
    private String slug;

    @Column(name = "nombre", nullable = false, length = 120)
    private String nombre;

    @Column(name = "direccion", nullable = false, length = 200)
    private String direccion;

    @Column(name = "telefono", nullable = false, length = 20)
    private String telefono;

    @Column(name = "email_contacto", length = 254)
    private String emailContacto;

    @Column(name = "instagram_url", length = 500)
    private String instagramUrl;

    /** Link de resena configurable por el dueno (Google Maps u otra URL http/https). */
    @Column(name = "url_resena", length = 500)
    private String urlResena;

    @Column(name = "logo_url", length = 255)
    private String logoUrl;

    @Column(name = "color_marca", nullable = false, length = 7, columnDefinition = "CHAR(7)")
    private String colorMarca;

    @Column(name = "zona_horaria", nullable = false, length = 50)
    private String zonaHoraria = "America/Lima";

    @Column(name = "moneda", nullable = false, length = 3, columnDefinition = "CHAR(3)")
    private String moneda = "PEN";

    // ------------------------- Configuración de agenda (Tajada 3) -------------------------

    @Column(name = "agenda_publica_activa", nullable = false)
    private boolean agendaPublicaActiva = true;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "retencion_min", nullable = false)
    private Integer retencionMin = 15;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "granularidad_min", nullable = false)
    private Integer granularidadMin = 30;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "antelacion_minima_min", nullable = false)
    private Integer antelacionMinimaMin = 60;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "horizonte_dias", nullable = false)
    private Integer horizonteDias = 30;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "ventana_cancelacion_min", nullable = false)
    private Integer ventanaCancelacionMin = 120;

    @JdbcTypeCode(SqlTypes.TINYINT)
    @Column(name = "max_citas_activas_telefono", nullable = false)
    private Integer maxCitasActivasTelefono = 1;

    @JdbcTypeCode(SqlTypes.TINYINT)
    @Column(name = "umbral_no_shows", nullable = false)
    private Integer umbralNoShows = 2;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "resena_cooldown_dias", nullable = false)
    private Integer resenaCooldownDias = 60;

    // -------------------------------------------------------------------------------------

    @Column(name = "creado_en", nullable = false, updatable = false)
    private Instant creadoEn;

    @Column(name = "actualizado_en", nullable = false)
    private Instant actualizadoEn;

    protected Negocio() {
        // Requerido por JPA.
    }

    public Negocio(String slug, String nombre, String direccion, String telefono, String colorMarca) {
        this.slug = slug;
        this.nombre = nombre;
        this.direccion = direccion;
        this.telefono = telefono;
        this.colorMarca = colorMarca;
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

    public String getSlug() {
        return slug;
    }

    public void setSlug(String slug) {
        this.slug = slug;
    }

    public String getNombre() {
        return nombre;
    }

    public void setNombre(String nombre) {
        this.nombre = nombre;
    }

    public String getDireccion() {
        return direccion;
    }

    public void setDireccion(String direccion) {
        this.direccion = direccion;
    }

    public String getTelefono() {
        return telefono;
    }

    public void setTelefono(String telefono) {
        this.telefono = telefono;
    }

    public String getEmailContacto() {
        return emailContacto;
    }

    public void setEmailContacto(String emailContacto) {
        this.emailContacto = emailContacto;
    }

    public String getInstagramUrl() {
        return instagramUrl;
    }

    public void setInstagramUrl(String instagramUrl) {
        this.instagramUrl = instagramUrl;
    }

    public String getUrlResena() {
        return urlResena;
    }

    public void setUrlResena(String urlResena) {
        this.urlResena = urlResena;
    }

    public String getLogoUrl() {
        return logoUrl;
    }

    public void setLogoUrl(String logoUrl) {
        this.logoUrl = logoUrl;
    }

    public String getColorMarca() {
        return colorMarca;
    }

    public void setColorMarca(String colorMarca) {
        this.colorMarca = colorMarca;
    }

    public String getZonaHoraria() {
        return zonaHoraria;
    }

    public void setZonaHoraria(String zonaHoraria) {
        this.zonaHoraria = zonaHoraria;
    }

    public String getMoneda() {
        return moneda;
    }

    public void setMoneda(String moneda) {
        this.moneda = moneda;
    }

    public boolean isAgendaPublicaActiva() {
        return agendaPublicaActiva;
    }

    public void setAgendaPublicaActiva(boolean agendaPublicaActiva) {
        this.agendaPublicaActiva = agendaPublicaActiva;
    }

    public int getRetencionMin() {
        return retencionMin;
    }

    public void setRetencionMin(int retencionMin) {
        this.retencionMin = retencionMin;
    }

    public int getGranularidadMin() {
        return granularidadMin;
    }

    public void setGranularidadMin(int granularidadMin) {
        this.granularidadMin = granularidadMin;
    }

    public int getAntelacionMinimaMin() {
        return antelacionMinimaMin;
    }

    public void setAntelacionMinimaMin(int antelacionMinimaMin) {
        this.antelacionMinimaMin = antelacionMinimaMin;
    }

    public int getHorizonteDias() {
        return horizonteDias;
    }

    public void setHorizonteDias(int horizonteDias) {
        this.horizonteDias = horizonteDias;
    }

    public int getVentanaCancelacionMin() {
        return ventanaCancelacionMin;
    }

    public void setVentanaCancelacionMin(int ventanaCancelacionMin) {
        this.ventanaCancelacionMin = ventanaCancelacionMin;
    }

    public int getMaxCitasActivasTelefono() {
        return maxCitasActivasTelefono;
    }

    public void setMaxCitasActivasTelefono(int maxCitasActivasTelefono) {
        this.maxCitasActivasTelefono = maxCitasActivasTelefono;
    }

    public int getUmbralNoShows() {
        return umbralNoShows;
    }

    public void setUmbralNoShows(int umbralNoShows) {
        this.umbralNoShows = umbralNoShows;
    }

    public int getResenaCooldownDias() {
        return resenaCooldownDias;
    }

    public void setResenaCooldownDias(int resenaCooldownDias) {
        this.resenaCooldownDias = resenaCooldownDias;
    }

    public Instant getCreadoEn() {
        return creadoEn;
    }

    public Instant getActualizadoEn() {
        return actualizadoEn;
    }
}
