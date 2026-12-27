package pe.terandigital.barberia.service.whatsapp;

import java.text.Normalizer;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import pe.terandigital.barberia.config.WhatsAppProperties;
import pe.terandigital.barberia.exception.SolicitudInvalidaException;
import pe.terandigital.barberia.model.EventoWhatsApp;
import pe.terandigital.barberia.model.EstadoNotificacion;
import pe.terandigital.barberia.model.Notificacion;
import pe.terandigital.barberia.repository.EventoWhatsAppRepository;
import pe.terandigital.barberia.repository.NotificacionRepository;
import pe.terandigital.barberia.service.AuditoriaService;
import pe.terandigital.barberia.service.NotificacionService;
import pe.terandigital.barberia.validation.TelefonoPeru;

/**
 * Procesa el webhook público de YCloud: valida firma, persiste el evento para idempotencia,
 * actualiza estados de entrega de notificaciones y registra opt-out por mensajes entrantes.
 *
 * <p>Ruta: {@code POST /api/publico/whatsapp/webhook}. Eventos:
 * {@code whatsapp.message.updated} y {@code whatsapp.inbound_message.received}. Cualquier otro
 * evento se persiste y se ignora con 204. Nunca se guarda el texto completo de conversaciones.
 */
@Service
public class WhatsAppWebhookService {

    public static final int MAX_BYTES = 256 * 1024;
    public static final String EVENTO_MENSAJE_ACTUALIZADO = "whatsapp.message.updated";
    public static final String EVENTO_MENSAJE_ENTRANTE = "whatsapp.inbound_message.received";

    private static final JsonMapper JSON = new JsonMapper();
    private static final Logger log = LoggerFactory.getLogger(WhatsAppWebhookService.class);

    private final WhatsAppProperties propiedades;
    private final EventoWhatsAppRepository eventoRepository;
    private final NotificacionRepository notificacionRepository;
    private final NotificacionService notificacionService;
    private final AuditoriaService auditoriaService;
    private final Clock reloj;
    private final TransactionTemplate transacciones;

    public WhatsAppWebhookService(
            WhatsAppProperties propiedades,
            EventoWhatsAppRepository eventoRepository,
            NotificacionRepository notificacionRepository,
            NotificacionService notificacionService,
            AuditoriaService auditoriaService,
            PlatformTransactionManager transactionManager,
            Clock reloj) {
        this.propiedades = propiedades;
        this.eventoRepository = eventoRepository;
        this.notificacionRepository = notificacionRepository;
        this.notificacionService = notificacionService;
        this.auditoriaService = auditoriaService;
        this.transacciones = new TransactionTemplate(transactionManager);
        this.reloj = reloj;
    }

    public ResultadoWebhook recibir(byte[] cuerpo, String encabezadoFirma) {
        if (!propiedades.activo()) {
            return ResultadoWebhook.DESHABILITADO;
        }
        byte[] bytes = cuerpo == null ? new byte[0] : cuerpo;
        if (bytes.length > MAX_BYTES) {
            return ResultadoWebhook.DEMASIADO_GRANDE;
        }
        long ahoraEpoch = reloj.instant().getEpochSecond();
        if (!FirmaWebhookYCloud.verificar(encabezadoFirma, bytes, propiedades.webhookSecret(), ahoraEpoch)) {
            return ResultadoWebhook.FIRMA_INVALIDA;
        }
        JsonNode raiz;
        try {
            raiz = JSON.readTree(bytes);
        } catch (RuntimeException ex) {
            return ResultadoWebhook.SOLICITUD_INVALIDA;
        }
        if (raiz == null || !raiz.isObject()) {
            return ResultadoWebhook.SOLICITUD_INVALIDA;
        }
        JsonNode idNode = raiz.get("id");
        JsonNode typeNode = raiz.get("type");
        if (idNode == null || !idNode.isTextual()
                || typeNode == null || !typeNode.isTextual()) {
            return ResultadoWebhook.SOLICITUD_INVALIDA;
        }
        String eventoId = idNode.stringValue();
        String tipo = typeNode.stringValue();
        if (eventoId.isBlank() || tipo.isBlank()
                || eventoId.length() > 100 || tipo.length() > 80) {
            return ResultadoWebhook.SOLICITUD_INVALIDA;
        }
        Instant ahora = reloj.instant().truncatedTo(ChronoUnit.SECONDS);
        try {
            Boolean duplicado = transacciones.execute(status -> procesarEnTransaccion(eventoId, tipo, raiz, ahora));
            return Boolean.TRUE.equals(duplicado) ? ResultadoWebhook.DUPLICADO : ResultadoWebhook.PROCESADO;
        } catch (RuntimeException ex) {
            if (esDuplicado(ex)) {
                try {
                    if (eventoRepository.existsByEventoId(eventoId)) {
                        return ResultadoWebhook.DUPLICADO;
                    }
                } catch (RuntimeException ignored) {
                    // Si tampoco se puede consultar, se responde 503 para que YCloud reintente.
                }
            }
            log.warn("No se pudo procesar el webhook de WhatsApp (eventoId={}): {}",
                    eventoId, ex.getClass().getSimpleName());
            return ResultadoWebhook.ERROR_PERSISTENCIA;
        }
    }

    private boolean procesarEnTransaccion(String eventoId, String tipo, JsonNode raiz, Instant ahora) {
        if (eventoRepository.existsByEventoId(eventoId)) {
            return true;
        }
        eventoRepository.saveAndFlush(new EventoWhatsApp(eventoId, tipo, ahora));
        if (EVENTO_MENSAJE_ACTUALIZADO.equals(tipo)) {
            procesarMensajeActualizado(raiz, ahora);
        } else if (EVENTO_MENSAJE_ENTRANTE.equals(tipo)) {
            procesarMensajeEntrante(raiz, ahora);
        }
        return false;
    }

    private void procesarMensajeActualizado(JsonNode raiz, Instant ahora) {
        JsonNode mensaje = raiz.get("whatsappMessage");
        if (mensaje == null || !mensaje.isObject()) {
            return;
        }
        String messageId = texto(mensaje, "id");
        String wamid = texto(mensaje, "wamid");
        String status = texto(mensaje, "status");
        Notificacion notificacion = null;
        if (messageId != null && !messageId.isBlank()) {
            notificacion = notificacionRepository.findFirstByProveedorMessageIdOrderByIdDesc(messageId).orElse(null);
        }
        if (notificacion == null && wamid != null && !wamid.isBlank()) {
            notificacion = notificacionRepository.findFirstByWamidOrderByIdDesc(wamid).orElse(null);
        }
        if (notificacion == null || status == null || status.isBlank()) {
            return;
        }
        if (notificacion.getEstado() == EstadoNotificacion.CANCELADA) {
            return;
        }
        String statusNormalizado = status.trim().toLowerCase(Locale.ROOT);
        EstadoNotificacion estadoAnterior = notificacion.getEstado();
        EstadoNotificacion nuevoEstado = transicionEstado(estadoAnterior, statusNormalizado);
        boolean cambio = false;

        if (wamid != null && !wamid.isBlank() && !wamid.equals(notificacion.getWamid())) {
            notificacion.setWamid(wamid);
            cambio = true;
        }
        if (nuevoEstado != null && nuevoEstado != estadoAnterior) {
            notificacion.setEstado(nuevoEstado);
            notificacion.setError("failed".equals(statusNormalizado) ? formatearError(mensaje) : null);
            cambio = true;
        } else if ("failed".equals(statusNormalizado) && estadoAnterior == EstadoNotificacion.FALLIDA) {
            String error = formatearError(mensaje);
            if (!error.equals(notificacion.getError())) {
                notificacion.setError(error);
                cambio = true;
            }
        }
        if (!cambio) {
            return;
        }
        notificacion.setActualizadoEn(ahora);
        notificacionRepository.saveAndFlush(notificacion);
        if (nuevoEstado != null && nuevoEstado != estadoAnterior) {
            Map<String, Object> datos = new LinkedHashMap<>();
            datos.put("notificacionId", notificacion.getId());
            datos.put("citaId", notificacion.getCita() == null ? null : notificacion.getCita().getId());
            datos.put("estadoAnterior", estadoAnterior.name());
            datos.put("estado", notificacion.getEstado().name());
            datos.put("statusProveedor", statusNormalizado);
            auditoriaService.registrar(
                    notificacion.getNegocio().getId(),
                    null,
                    NotificacionService.ACCION_ESTADO,
                    "notificacion",
                    notificacion.getId(),
                    datos);
        }
    }

    private static EstadoNotificacion transicionEstado(
            EstadoNotificacion actual, String statusNormalizado) {
        if (actual == EstadoNotificacion.CANCELADA || actual == EstadoNotificacion.LEIDA) {
            return null;
        }
        return switch (statusNormalizado) {
            case "accepted" -> null;
            case "sent" -> (actual == EstadoNotificacion.PENDIENTE
                    || actual == EstadoNotificacion.ENVIANDO
                    || actual == EstadoNotificacion.ENVIADA)
                    ? EstadoNotificacion.ENVIADA
                    : null;
            case "delivered" -> actual == EstadoNotificacion.ENTREGADA
                    ? null
                    : EstadoNotificacion.ENTREGADA;
            case "read" -> EstadoNotificacion.LEIDA;
            case "failed" -> (actual == EstadoNotificacion.PENDIENTE
                    || actual == EstadoNotificacion.ENVIANDO
                    || actual == EstadoNotificacion.ENVIADA)
                    ? EstadoNotificacion.FALLIDA
                    : null;
            default -> null;
        };
    }

    private void procesarMensajeEntrante(JsonNode raiz, Instant ahora) {
        JsonNode entrante = raiz.get("whatsappInboundMessage");
        if (entrante == null || !entrante.isObject()) {
            return;
        }
        String tipo = texto(entrante, "type");
        if (tipo != null && !tipo.isBlank() && !"text".equalsIgnoreCase(tipo.trim())) {
            return;
        }
        JsonNode textoNode = entrante.get("text");
        String cuerpo = textoNode != null && textoNode.isObject() ? texto(textoNode, "body") : null;
        if (cuerpo == null || cuerpo.isBlank()) {
            return;
        }
        String from = texto(entrante, "from");
        if (from == null || from.isBlank()) {
            return;
        }
        String telefono;
        try {
            telefono = TelefonoPeru.normalizar(from.trim());
        } catch (SolicitudInvalidaException ex) {
            return;
        }
        if (esPalabraOptOut(cuerpo)) {
            notificacionService.registrarOptOutPorTelefono(telefono, ahora);
        }
    }

    /** Normaliza trim + mayúsculas + sin diacríticos y reconoce BAJA, STOP o NO MAS. */
    public static boolean esPalabraOptOut(String texto) {
        if (texto == null) {
            return false;
        }
        String normalizado = Normalizer.normalize(
                        texto.trim().toUpperCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        return "BAJA".equals(normalizado)
                || "STOP".equals(normalizado)
                || "NO MAS".equals(normalizado);
    }

    private static String formatearError(JsonNode mensaje) {
        String errorCode = texto(mensaje, "errorCode");
        String errorMessage = texto(mensaje, "errorMessage");
        boolean tieneCodigo = errorCode != null && !errorCode.isBlank();
        boolean tieneMensaje = errorMessage != null && !errorMessage.isBlank();
        String resultado;
        if (tieneCodigo && tieneMensaje) {
            resultado = errorCode.trim() + ": " + errorMessage.trim();
        } else if (tieneCodigo) {
            resultado = errorCode.trim();
        } else if (tieneMensaje) {
            resultado = errorMessage.trim();
        } else {
            resultado = "FALLO_WHATSAPP";
        }
        return resultado.length() > 500 ? resultado.substring(0, 500) : resultado;
    }

    private static String texto(JsonNode nodo, String campo) {
        if (nodo == null || !nodo.isObject()) {
            return null;
        }
        JsonNode valor = nodo.get(campo);
        if (valor == null || valor.isNull()) {
            return null;
        }
        if (valor.isTextual()) {
            return valor.stringValue();
        }
        if (valor.isNumber() || valor.isBoolean()) {
            return valor.asString();
        }
        return null;
    }

    private static boolean esDuplicado(RuntimeException ex) {
        Throwable actual = ex;
        while (actual != null) {
            if (actual instanceof DataIntegrityViolationException) {
                return true;
            }
            actual = actual.getCause();
        }
        return false;
    }
}
