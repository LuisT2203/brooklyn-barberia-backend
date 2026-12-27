package pe.terandigital.barberia.model;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Registro de eventos ya procesados del webhook de WhatsApp (idempotencia por {@code evento_id}).
 * La tabla queda creada en V10; el procesamiento del webhook llega en la siguiente fase.
 */
@Entity
@Table(name = "evento_whatsapp")
public class EventoWhatsApp {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "evento_id", nullable = false, length = 100, unique = true)
    private String eventoId;

    @Column(name = "tipo", nullable = false, length = 80)
    private String tipo;

    @Column(name = "recibido_en", nullable = false)
    private Instant recibidoEn;

    protected EventoWhatsApp() {
        // Requerido por JPA.
    }

    public EventoWhatsApp(String eventoId, String tipo, Instant recibidoEn) {
        this.eventoId = eventoId;
        this.tipo = tipo;
        this.recibidoEn = recibidoEn;
    }

    public Long getId() {
        return id;
    }

    public String getEventoId() {
        return eventoId;
    }

    public String getTipo() {
        return tipo;
    }

    public Instant getRecibidoEn() {
        return recibidoEn;
    }
}
