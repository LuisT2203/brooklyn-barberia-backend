package pe.terandigital.barberia.soporte;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/**
 * Reloj controlable para pruebas de expiración de bloqueos sin usar sleeps.
 */
public class MutableClock extends Clock {

    private volatile Instant instante;

    public MutableClock(Instant inicial) {
        this.instante = inicial;
    }

    public void fijar(Instant nuevo) {
        this.instante = nuevo;
    }

    public void avanzar(Duration duracion) {
        this.instante = this.instante.plus(duracion);
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return this;
    }

    @Override
    public Instant instant() {
        return instante;
    }
}
