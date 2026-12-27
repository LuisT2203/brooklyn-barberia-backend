package pe.terandigital.barberia.service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import pe.terandigital.barberia.config.LimitesPublicos;
import pe.terandigital.barberia.config.WhatsAppProperties;
import pe.terandigital.barberia.exception.ConflictoConCodigoException;
import pe.terandigital.barberia.exception.DemasiadasSolicitudesException;
import pe.terandigital.barberia.model.CodigoWhatsApp;
import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.model.PropositoCodigoWhatsApp;
import pe.terandigital.barberia.repository.ClienteRepository;
import pe.terandigital.barberia.repository.CodigoWhatsAppRepository;
import pe.terandigital.barberia.service.whatsapp.EnvioPlantillaWhatsApp;
import pe.terandigital.barberia.service.whatsapp.ErrorEnvioWhatsAppException;
import pe.terandigital.barberia.service.whatsapp.ProveedorWhatsApp;

/**
 * Emisión, envío y verificación del código OTP de WhatsApp para teléfonos de clientes.
 *
 * <p>Reglas: código de 6 dígitos con {@link SecureRandom}; se guarda solo HMAC-SHA256
 * hexadecimal con {@code WHATSAPP_OTP_PEPPER}; vence a los 10 minutos; máximo 5 intentos;
 * un solo código activo por teléfono y propósito (emitir invalida los anteriores); cooldown de
 * 60 segundos para reenvíos explícitos; máximo 3 emisiones por teléfono en una hora; la
 * comparación es en tiempo constante. Nunca se registra el código ni su hash en logs,
 * auditoría ni respuestas.
 */
@Service
public class CodigoWhatsAppService {

    public static final String MENSAJE_CODIGO_INVALIDO =
            "Código inválido o vencido. Solicita un nuevo código.";
    public static final String CODIGO_OPT_OUT = "MENSAJES_WHATSAPP_DESACTIVADOS";
    public static final String MENSAJE_OPT_OUT =
            "Este número no recibe mensajes de WhatsApp porque se dio de baja. "
                    + "El negocio puede confirmar tu cita sin verificación.";
    public static final String ACCION_CODIGO_ENVIADO = "telefono.codigo_enviado";
    public static final String ACCION_CODIGO_FALLIDO = "telefono.codigo_fallido";
    public static final String ACCION_TELEFONO_VERIFICADO = "telefono.verificado";

    public static final int LONGITUD_CODIGO = 6;
    public static final Duration VIGENCIA_CODIGO = Duration.ofMinutes(10);
    public static final int MAX_INTENTOS = 5;
    public static final Duration COOLDOWN_REENVIO = Duration.ofSeconds(60);
    public static final int MAX_ENVIOS_POR_HORA = 3;

    private static final PropositoCodigoWhatsApp PROPOSITO = PropositoCodigoWhatsApp.VERIFICAR_TELEFONO;
    private static final Duration VENTANA_ENVIOS = Duration.ofHours(1);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Logger log = LoggerFactory.getLogger(CodigoWhatsAppService.class);

    private final CodigoWhatsAppRepository codigoRepository;
    private final ClienteRepository clienteRepository;
    private final ProveedorWhatsApp proveedor;
    private final WhatsAppProperties propiedades;
    private final AuditoriaService auditoriaService;
    private final LimitesPublicos limites;
    private final Clock reloj;

    public CodigoWhatsAppService(
            CodigoWhatsAppRepository codigoRepository,
            ClienteRepository clienteRepository,
            ProveedorWhatsApp proveedor,
            WhatsAppProperties propiedades,
            AuditoriaService auditoriaService,
            LimitesPublicos limites,
            Clock reloj) {
        this.codigoRepository = codigoRepository;
        this.clienteRepository = clienteRepository;
        this.proveedor = proveedor;
        this.propiedades = propiedades;
        this.auditoriaService = auditoriaService;
        this.limites = limites;
        this.reloj = reloj;
    }

    /** Código emitido pendiente de envío; su {@code toString} oculta el código en claro. */
    public record CodigoEmitido(Long id, String codigoPlano) {

        @Override
        public String toString() {
            return "CodigoEmitido[id=" + id + ", codigo=<oculto>]";
        }
    }

    public enum ResultadoVerificacion {
        OK,
        INVALIDO
    }

    /**
     * Emite un código nuevo para el teléfono del cliente e invalida los activos anteriores.
     * Si {@code aplicarCooldown} es true (reenvío explícito) exige 60 s desde el último envío
     * exitoso. Siempre aplica el tope de 3 emisiones por teléfono en la última hora.
     */
    @Transactional
    public CodigoEmitido emitirCodigo(Negocio negocio, Cliente cliente, Instant ahora, boolean aplicarCooldown) {
        if (cliente.estaOptOutMensajes()) {
            throw new ConflictoConCodigoException(CODIGO_OPT_OUT, MENSAJE_OPT_OUT);
        }
        Instant momento = ahora.truncatedTo(ChronoUnit.SECONDS);
        Long negocioId = negocio.getId();
        String telefono = cliente.getTelefonoE164();

        if (aplicarCooldown) {
            Instant ultimoEnvio = codigoRepository.buscarUltimoEnvio(negocioId, telefono, PROPOSITO);
            long espera = segundosCooldownRestantes(ultimoEnvio, momento);
            if (espera > 0) {
                throw new DemasiadasSolicitudesException(
                        "Espera " + espera + " s antes de pedir otro código.", espera);
            }
        }

        Instant desde = momento.minus(VENTANA_ENVIOS);
        long enviadosUltimaHora = codigoRepository.contarCreadosDesde(
                negocioId, telefono, PROPOSITO, desde);
        if (enviadosUltimaHora >= MAX_ENVIOS_POR_HORA) {
            Instant primero = codigoRepository.buscarPrimeroCreadoDesde(
                    negocioId, telefono, PROPOSITO, desde);
            throw new DemasiadasSolicitudesException(
                    "Ya pediste varios códigos para este número. Espera una hora antes de intentarlo de nuevo.",
                    segundosHastaVentana(primero, momento));
        }
        if (aplicarCooldown) {
            // Bucket en memoria solo para reenvíos explícitos que ya pasaron cooldown y tope;
            // no consume cuota un intento rechazado por cooldown. El tope de 3 emisiones/hora
            // por teléfono (incluida la emisión inicial) lo garantiza el conteo en base.
            limites.exigirReenvioTelefono(telefono);
        }

        List<CodigoWhatsApp> activos = codigoRepository.buscarActivosParaActualizar(
                negocioId, telefono, PROPOSITO);
        for (CodigoWhatsApp activo : activos) {
            activo.marcarConsumido(momento);
        }

        String codigoPlano = generarCodigo();
        String hash = hashCodigo(codigoPlano, propiedades.otpPepper());
        CodigoWhatsApp nuevo = new CodigoWhatsApp(
                negocio,
                cliente,
                telefono,
                PROPOSITO,
                hash,
                momento.plus(VIGENCIA_CODIGO),
                MAX_INTENTOS,
                momento);
        CodigoWhatsApp guardado = codigoRepository.saveAndFlush(nuevo);
        return new CodigoEmitido(guardado.getId(), codigoPlano);
    }

    /**
     * Valida el código contra el código activo del teléfono y, si es correcto, lo consume,
     * marca el teléfono como verificado y audita {@code telefono.verificado}. Los fallos no
     * lanzan excepción aquí (el llamador responde el error genérico y la transacción debe
     * conservar los intentos/invalidaciones). El llamador debe tener bloqueada la fila del
     * cliente y ejecutarse en transacción.
     */
    @Transactional
    public ResultadoVerificacion verificarCodigo(
            Long negocioId, Cliente cliente, String codigoIngresado, Long citaId, Instant ahora) {
        Instant momento = ahora.truncatedTo(ChronoUnit.SECONDS);
        List<CodigoWhatsApp> activos = codigoRepository.buscarActivosParaActualizar(
                negocioId, cliente.getTelefonoE164(), PROPOSITO);
        if (activos.isEmpty()) {
            return ResultadoVerificacion.INVALIDO;
        }
        CodigoWhatsApp codigo = activos.get(0);
        for (int i = 1; i < activos.size(); i++) {
            activos.get(i).marcarConsumido(momento);
        }

        if (expirado(codigo.getExpiraEn(), momento)) {
            codigo.marcarConsumido(momento);
            codigoRepository.saveAndFlush(codigo);
            return ResultadoVerificacion.INVALIDO;
        }
        if (intentosAgotados(codigo.getIntentos(), codigo.getMaxIntentos())) {
            codigo.marcarConsumido(momento);
            codigoRepository.saveAndFlush(codigo);
            return ResultadoVerificacion.INVALIDO;
        }
        if (codigoIngresado == null || !codigoIngresado.matches("\\d{" + LONGITUD_CODIGO + "}")) {
            return ResultadoVerificacion.INVALIDO;
        }

        if (!coincideCodigo(codigoIngresado, codigo.getCodigoHash(), propiedades.otpPepper())) {
            codigo.setIntentos(codigo.getIntentos() + 1);
            if (intentosAgotados(codigo.getIntentos(), codigo.getMaxIntentos())) {
                codigo.marcarConsumido(momento);
            }
            codigoRepository.saveAndFlush(codigo);
            return ResultadoVerificacion.INVALIDO;
        }

        codigo.marcarConsumido(momento);
        codigoRepository.saveAndFlush(codigo);
        cliente.marcarTelefonoVerificado(momento);
        clienteRepository.saveAndFlush(cliente);

        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("citaId", citaId);
        datos.put("proposito", PROPOSITO.name());
        datos.put("codigoId", codigo.getId());
        auditoriaService.registrar(
                negocioId, null, ACCION_TELEFONO_VERIFICADO, "cliente", cliente.getId(), datos);
        return ResultadoVerificacion.OK;
    }

    /**
     * Envía la plantilla {@code verificacion_telefono} en modo síncrono por el proveedor y
     * registra el resultado en la misma transacción nueva (se invoca después del commit de la
     * reserva/reenvío, fuera de su transacción). Nunca propaga errores del proveedor: deja el
     * código creado, audita {@code telefono.codigo_fallido} y devuelve false.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean enviarCodigo(Long codigoId, String codigoPlano, Long citaId) {
        CodigoWhatsApp codigo = codigoRepository.findById(codigoId).orElse(null);
        if (codigo == null) {
            return false;
        }
        Instant ahora = reloj.instant().truncatedTo(ChronoUnit.SECONDS);
        Long negocioId = codigo.getNegocio().getId();
        Cliente cliente = codigo.getCliente();
        Long clienteId = cliente == null ? null : cliente.getId();
        if (cliente != null && cliente.estaOptOutMensajes()) {
            log.warn("Envío de código WhatsApp omitido por opt-out (codigoId={})", codigoId);
            return false;
        }

        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("codigoId", codigoId);
        datos.put("citaId", citaId);
        datos.put("proposito", codigo.getProposito().name());
        datos.put("plantilla", propiedades.plantillaVerificacion());

        try {
            EnvioPlantillaWhatsApp envio = new EnvioPlantillaWhatsApp(
                    codigo.getTelefonoE164(),
                    propiedades.plantillaVerificacion(),
                    List.of(codigoPlano),
                    // Authentication Copy code: YCloud espera el mismo código en el body y en el botón.
                    codigoPlano,
                    "otp-" + codigo.getId(),
                    true);
            proveedor.enviarPlantilla(envio);
            codigo.setUltimoEnvioEn(ahora);
            codigoRepository.saveAndFlush(codigo);

            datos.put("proveedor", propiedades.proveedor());
            datos.put("enviado", true);
            auditoriaService.registrar(
                    negocioId, null, ACCION_CODIGO_ENVIADO, "cliente", clienteId, datos);
            return true;
        } catch (RuntimeException ex) {
            String motivo = motivoSeguro(ex);
            log.warn("Envío de código WhatsApp fallido (codigoId={}): {}", codigoId, motivo);
            try {
                datos.put("proveedor", propiedades.proveedor());
                datos.put("motivo", motivo);
                auditoriaService.registrar(
                        negocioId, null, ACCION_CODIGO_FALLIDO, "cliente", clienteId, datos);
            } catch (RuntimeException errorAuditoria) {
                log.warn("No se pudo auditar el fallo de envío del código WhatsApp (codigoId={})", codigoId);
            }
            return false;
        }
    }

    // ------------------------------------------------------------------ Utilidades testeables

    static String generarCodigo() {
        return String.format("%0" + LONGITUD_CODIGO + "d", RANDOM.nextInt(1_000_000));
    }

    /** HMAC-SHA256 hexadecimal (minúsculas, 64 caracteres) del código con el pepper. */
    static String hashCodigo(String codigo, String pepper) {
        if (codigo == null || pepper == null || pepper.isBlank()) {
            throw new IllegalStateException("Falta el pepper del código OTP");
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(pepper.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] resultado = mac.doFinal(codigo.getBytes(StandardCharsets.US_ASCII));
            return HexFormat.of().formatHex(resultado);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("No se pudo calcular el hash del código OTP");
        }
    }

    /** Comparación en tiempo constante del código ingresado contra el hash guardado. */
    static boolean coincideCodigo(String codigoIngresado, String hashGuardado, String pepper) {
        if (codigoIngresado == null || hashGuardado == null) {
            return false;
        }
        String calculado = hashCodigo(codigoIngresado, pepper);
        return MessageDigest.isEqual(
                calculado.getBytes(StandardCharsets.US_ASCII),
                hashGuardado.getBytes(StandardCharsets.US_ASCII));
    }

    /** Un código vence cuando {@code expira_en <= ahora}. */
    static boolean expirado(Instant expiraEn, Instant ahora) {
        return expiraEn == null || !ahora.isBefore(expiraEn);
    }

    static boolean intentosAgotados(int intentos, int maxIntentos) {
        return intentos >= maxIntentos;
    }

    static long segundosCooldownRestantes(Instant ultimoEnvioEn, Instant ahora) {
        if (ultimoEnvioEn == null) {
            return 0;
        }
        return segundosHasta(ahora, ultimoEnvioEn.plus(COOLDOWN_REENVIO));
    }

    static long segundosHastaVentana(Instant primeroEnVentana, Instant ahora) {
        if (primeroEnVentana == null) {
            return VENTANA_ENVIOS.toSeconds();
        }
        return segundosHasta(ahora, primeroEnVentana.plus(VENTANA_ENVIOS));
    }

    private static long segundosHasta(Instant ahora, Instant fin) {
        long milisegundos = Duration.between(ahora, fin).toMillis();
        if (milisegundos <= 0) {
            return 0;
        }
        return (milisegundos + 999) / 1000;
    }

    private static String motivoSeguro(RuntimeException ex) {
        String motivo = ex instanceof ErrorEnvioWhatsAppException error
                ? error.getMotivo()
                : ex.getClass().getSimpleName();
        if (motivo == null || motivo.isBlank()) {
            return "ERROR_ENVIO";
        }
        return motivo.length() > 80 ? motivo.substring(0, 80) : motivo;
    }
}
