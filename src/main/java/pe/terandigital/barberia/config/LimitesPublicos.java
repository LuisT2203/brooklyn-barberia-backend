package pe.terandigital.barberia.config;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import pe.terandigital.barberia.exception.DemasiadasSolicitudesException;

import pe.terandigital.barberia.service.LimiteUsoService;
/**
 * Límites de uso de la API pública (valores configurables en {@code app.publico.*}):
 * <ul>
 *   <li>Consultas por IP (catálogo no; disponibilidad, detalle por token, tarjeta pública, .ics): 120 por minuto.</li>
 *   <li>Escrituras por IP (crear reserva, reprogramar, cancelar): 20 cada 10 minutos.</li>
 *   <li>Creaciones por teléfono normalizado: 8 cada 10 minutos.</li>
 *   <li>Crear tarjeta desde "Quiero mi tarjeta": 10 por hora por IP y 3 por hora por teléfono
 *       normalizado (RF-PU-08 / doc 06; buckets independientes de la reserva).</li>
 *   <li>Verificar teléfono (OTP): 10 intentos cada 10 minutos por IP y 20 por hora por
 *       teléfono normalizado.</li>
 *   <li>Reenviar código OTP: 10 por hora por IP y 3 por hora por teléfono normalizado
 *       (además del cooldown de 60 s y del tope propio de emisiones del servicio OTP).</li>
 * </ul>
 * Son límites simples en memoria pensados para un solo nodo; se documentan como deuda para
 * producción (por ejemplo, Redis o Bucket4j si hubiera varias instancias).
 */
@Component
public class LimitesPublicos {

    public static final Duration VENTANA_CONSULTA = Duration.ofMinutes(1);
    public static final Duration VENTANA_ESCRITURA = Duration.ofMinutes(10);
    public static final Duration VENTANA_TELEFONO = Duration.ofMinutes(10);
    public static final Duration VENTANA_TARJETA = Duration.ofHours(1);
    public static final Duration VENTANA_VERIFICACION = Duration.ofMinutes(10);
    public static final Duration VENTANA_OTP_HORA = Duration.ofHours(1);

    private static final String MENSAJE_CONSULTA =
            "Demasiadas solicitudes. Espera un momento e inténtalo de nuevo.";
    private static final String MENSAJE_ESCRITURA =
            "Demasiados intentos. Espera unos minutos antes de volver a intentarlo.";
    private static final String MENSAJE_TELEFONO =
            "Demasiados intentos para este número. Espera unos minutos antes de volver a intentarlo.";
    private static final String MENSAJE_TARJETA_IP =
            "Demasiadas solicitudes para crear tarjetas. Espera un momento e inténtalo de nuevo.";
    private static final String MENSAJE_TARJETA_TELEFONO =
            "Demasiados intentos para este número. Espera una hora antes de volver a intentarlo.";
    private static final String MENSAJE_VERIFICACION_IP =
            "Demasiados intentos de verificación. Espera unos minutos antes de intentarlo de nuevo.";
    private static final String MENSAJE_VERIFICACION_TELEFONO =
            "Demasiados intentos de verificación para este número. Espera una hora antes de intentarlo de nuevo.";
    private static final String MENSAJE_REENVIO_IP =
            "Demasiadas solicitudes de código. Espera una hora antes de intentarlo de nuevo.";
    private static final String MENSAJE_REENVIO_TELEFONO =
            "Ya pediste varios códigos para este número. Espera una hora antes de intentarlo de nuevo.";

    private final LimiteUsoService limiteUsoService;
    private final int consultaPorIp;
    private final int escrituraPorIp;
    private final int creacionesPorTelefono;
    private final int tarjetasPorIp;
    private final int tarjetasPorTelefono;
    private final int verificacionesPorIp;
    private final int verificacionesPorTelefono;
    private final int reenviosPorIp;
    private final int reenviosPorTelefono;

    public LimitesPublicos(
            LimiteUsoService limiteUsoService,
            @Value("${app.publico.limite-consulta-ip:120}") int consultaPorIp,
            @Value("${app.publico.limite-escritura-ip:20}") int escrituraPorIp,
            @Value("${app.publico.limite-telefono:8}") int creacionesPorTelefono,
            @Value("${app.publico.limite-tarjeta-ip:10}") int tarjetasPorIp,
            @Value("${app.publico.limite-tarjeta-telefono:3}") int tarjetasPorTelefono,
            @Value("${app.publico.limite-verificacion-ip:10}") int verificacionesPorIp,
            @Value("${app.publico.limite-verificacion-telefono:20}") int verificacionesPorTelefono,
            @Value("${app.publico.limite-reenvio-ip:10}") int reenviosPorIp,
            @Value("${app.publico.limite-reenvio-telefono:3}") int reenviosPorTelefono) {
        this.limiteUsoService = limiteUsoService;
        this.consultaPorIp = consultaPorIp;
        this.escrituraPorIp = escrituraPorIp;
        this.creacionesPorTelefono = creacionesPorTelefono;
        this.tarjetasPorIp = tarjetasPorIp;
        this.tarjetasPorTelefono = tarjetasPorTelefono;
        this.verificacionesPorIp = verificacionesPorIp;
        this.verificacionesPorTelefono = verificacionesPorTelefono;
        this.reenviosPorIp = reenviosPorIp;
        this.reenviosPorTelefono = reenviosPorTelefono;
    }

    /** Cuenta una consulta pública (disponibilidad, detalle, reprogramar-consulta, .ics) por IP. */
    public void exigirConsulta(String ip) {
        long espera = limiteUsoService.registrarIntento("consulta-ip", ip, consultaPorIp, VENTANA_CONSULTA);
        if (espera > 0) {
            throw new DemasiadasSolicitudesException(MENSAJE_CONSULTA, espera);
        }
    }

    /** Cuenta una escritura pública (crear, reprogramar, cancelar) por IP. */
    public void exigirEscritura(String ip) {
        long espera = limiteUsoService.registrarIntento("escritura-ip", ip, escrituraPorIp, VENTANA_ESCRITURA);
        if (espera > 0) {
            throw new DemasiadasSolicitudesException(MENSAJE_ESCRITURA, espera);
        }
    }

    /** Cuenta una creación de reserva por teléfono normalizado (+51XXXXXXXXX). */
    public void exigirTelefono(String telefonoE164) {
        long espera = limiteUsoService.registrarIntento(
                "crear-telefono", telefonoE164, creacionesPorTelefono, VENTANA_TELEFONO);
        if (espera > 0) {
            throw new DemasiadasSolicitudesException(MENSAJE_TELEFONO, espera);
        }
    }

    /** Cuenta una solicitud de "Quiero mi tarjeta" por IP (10 por hora por defecto). */
    public void exigirTarjetaIp(String ip) {
        long espera = limiteUsoService.registrarIntento("tarjeta-ip", ip, tarjetasPorIp, VENTANA_TARJETA);
        if (espera > 0) {
            throw new DemasiadasSolicitudesException(MENSAJE_TARJETA_IP, espera);
        }
    }

    /** Cuenta una solicitud de "Quiero mi tarjeta" por teléfono normalizado (3 por hora por defecto). */
    public void exigirTarjetaTelefono(String telefonoE164) {
        long espera = limiteUsoService.registrarIntento(
                "tarjeta-telefono", telefonoE164, tarjetasPorTelefono, VENTANA_TARJETA);
        if (espera > 0) {
            throw new DemasiadasSolicitudesException(MENSAJE_TARJETA_TELEFONO, espera);
        }
    }

    /** Cuenta un intento de verificación de teléfono por IP (10 cada 10 minutos por defecto). */
    public void exigirVerificacionIp(String ip) {
        long espera = limiteUsoService.registrarIntento(
                "verificacion-ip", ip, verificacionesPorIp, VENTANA_VERIFICACION);
        if (espera > 0) {
            throw new DemasiadasSolicitudesException(MENSAJE_VERIFICACION_IP, espera);
        }
    }

    /** Cuenta un intento de verificación de teléfono por teléfono normalizado (20 por hora por defecto). */
    public void exigirVerificacionTelefono(String telefonoE164) {
        long espera = limiteUsoService.registrarIntento(
                "verificacion-telefono", telefonoE164, verificacionesPorTelefono, VENTANA_OTP_HORA);
        if (espera > 0) {
            throw new DemasiadasSolicitudesException(MENSAJE_VERIFICACION_TELEFONO, espera);
        }
    }

    /** Cuenta una solicitud de reenvío de código por IP (10 por hora por defecto). */
    public void exigirReenvioIp(String ip) {
        long espera = limiteUsoService.registrarIntento(
                "reenvio-ip", ip, reenviosPorIp, VENTANA_OTP_HORA);
        if (espera > 0) {
            throw new DemasiadasSolicitudesException(MENSAJE_REENVIO_IP, espera);
        }
    }

    /** Cuenta una solicitud de reenvío de código por teléfono normalizado (3 por hora por defecto). */
    public void exigirReenvioTelefono(String telefonoE164) {
        long espera = limiteUsoService.registrarIntento(
                "reenvio-telefono", telefonoE164, reenviosPorTelefono, VENTANA_OTP_HORA);
        if (espera > 0) {
            throw new DemasiadasSolicitudesException(MENSAJE_REENVIO_TELEFONO, espera);
        }
    }
}
