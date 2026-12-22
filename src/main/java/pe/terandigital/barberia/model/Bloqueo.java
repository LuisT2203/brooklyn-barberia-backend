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
import jakarta.persistence.Table;

/**
 * Bloqueo de agenda (feriado, vacaciones, descanso o ausencia). {@code barbero} null significa
 * que aplica a todo el negocio. {@code inicio} y {@code fin} se guardan en UTC; la API los expone
 * como fecha-hora local del negocio. Si se borra el barbero, sus bloqueos se eliminan en cascada.
 */
@Entity
@Table(name = "bloqueo")
public class Bloqueo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "negocio_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_bloqueo_negocio"))
    private Negocio negocio;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "barbero_id", foreignKey = @ForeignKey(name = "fk_bloqueo_barbero"))
    private Barbero barbero;

    @Column(name = "inicio", nullable = false)
    private Instant inicio;

    @Column(name = "fin", nullable = false)
    private Instant fin;

    @Column(name = "motivo", nullable = false, length = 200)
    private String motivo;

    protected Bloqueo() {
        // Requerido por JPA.
    }

    public Bloqueo(Negocio negocio, Barbero barbero, Instant inicio, Instant fin, String motivo) {
        this.negocio = negocio;
        this.barbero = barbero;
        this.inicio = inicio;
        this.fin = fin;
        this.motivo = motivo;
    }

    public Long getId() {
        return id;
    }

    public Negocio getNegocio() {
        return negocio;
    }

    public Barbero getBarbero() {
        return barbero;
    }

    public Instant getInicio() {
        return inicio;
    }

    public Instant getFin() {
        return fin;
    }

    public String getMotivo() {
        return motivo;
    }
}
