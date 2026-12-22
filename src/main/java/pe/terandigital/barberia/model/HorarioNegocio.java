package pe.terandigital.barberia.model;

import java.time.LocalTime;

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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Tramo horario semanal del negocio. {@code diaSemana} usa ISO: 1 = lunes ... 7 = domingo.
 * Puede haber varios tramos por día (por ejemplo, mañana y tarde con un corte al mediodía).
 */
@Entity
@Table(name = "horario_negocio")
public class HorarioNegocio {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "negocio_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_horario_negocio_negocio"))
    private Negocio negocio;

    @JdbcTypeCode(SqlTypes.TINYINT)
    @Column(name = "dia_semana", nullable = false)
    private Integer diaSemana;

    @JdbcTypeCode(SqlTypes.LOCAL_TIME)
    @Column(name = "hora_inicio", nullable = false)
    private LocalTime horaInicio;

    @JdbcTypeCode(SqlTypes.LOCAL_TIME)
    @Column(name = "hora_fin", nullable = false)
    private LocalTime horaFin;

    protected HorarioNegocio() {
        // Requerido por JPA.
    }

    public HorarioNegocio(Negocio negocio, int diaSemana, LocalTime horaInicio, LocalTime horaFin) {
        this.negocio = negocio;
        this.diaSemana = diaSemana;
        this.horaInicio = horaInicio;
        this.horaFin = horaFin;
    }

    public Long getId() {
        return id;
    }

    public Negocio getNegocio() {
        return negocio;
    }

    public int getDiaSemana() {
        return diaSemana;
    }

    public LocalTime getHoraInicio() {
        return horaInicio;
    }

    public LocalTime getHoraFin() {
        return horaFin;
    }
}
