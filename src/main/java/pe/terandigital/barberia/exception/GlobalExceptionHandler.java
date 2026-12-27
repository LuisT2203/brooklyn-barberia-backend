package pe.terandigital.barberia.exception;

import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import pe.terandigital.barberia.dto.CruceCitaRespuesta;
import pe.terandigital.barberia.dto.ApiError;
import pe.terandigital.barberia.model.Negocio;
/**
 * Traduce excepciones a respuestas JSON con el formato {@code { "mensaje": "..." }}.
 * Nunca expone stacktraces ni detalles internos al cliente.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(CredencialesInvalidasException.class)
    public ResponseEntity<ApiError> credencialesInvalidas() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(new ApiError("Credenciales inválidas"));
    }

    @ExceptionHandler(NoAutenticadoException.class)
    public ResponseEntity<ApiError> noAutenticado() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(new ApiError("No autenticado"));
    }

    @ExceptionHandler(DemasiadosIntentosException.class)
    public ResponseEntity<ApiError> demasiadosIntentos(DemasiadosIntentosException ex) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, Long.toString(ex.getSegundosRestantes()))
                .body(new ApiError("Demasiados intentos. Espera unos minutos."));
    }

    @ExceptionHandler(NegocioNoEncontradoException.class)
    public ResponseEntity<ApiError> negocioNoEncontrado() {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ApiError("Negocio no encontrado"));
    }

    @ExceptionHandler(RecursoNoEncontradoException.class)
    public ResponseEntity<ApiError> recursoNoEncontrado(RecursoNoEncontradoException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ApiError(ex.getMessage()));
    }

    @ExceptionHandler(ConflictoException.class)
    public ResponseEntity<ApiError> conflicto(ConflictoException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ApiError(ex.getMessage()));
    }

    /** Conflicto de negocio con código (p. ej. AGENDA_INACTIVA, HORARIO_NO_DISPONIBLE). */
    @ExceptionHandler(ConflictoConCodigoException.class)
    public ResponseEntity<ApiError> conflictoConCodigo(ConflictoConCodigoException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ApiError(ex.getMessage(), ex.getCodigo()));
    }

    /** Límite de uso de la API pública: 429 con Retry-After en segundos. */
    @ExceptionHandler(DemasiadasSolicitudesException.class)
    public ResponseEntity<ApiError> demasiadasSolicitudes(DemasiadasSolicitudesException ex) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, Long.toString(ex.getSegundosRestantes()))
                .body(new ApiError(ex.getMessage(), "DEMASIADAS_SOLICITUDES"));
    }

    /** Solape de cita manual: 409 con código legible y la lista de citas cruzadas. */
    @ExceptionHandler(CruceCitaException.class)
    public ResponseEntity<CruceCitaRespuesta> cruceCita(CruceCitaException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new CruceCitaRespuesta(ex.getMessage(), ex.getCodigo(), ex.getCruces()));
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiError> parametroFaltante() {
        return ResponseEntity.badRequest()
                .body(new ApiError("Solicitud inválida"));
    }

    @ExceptionHandler(SolicitudInvalidaException.class)
    public ResponseEntity<ApiError> solicitudInvalida(SolicitudInvalidaException ex) {
        return ResponseEntity.badRequest()
                .body(new ApiError(ex.getMessage()));
    }

    /** Verificación humana Turnstile fallida en reserva pública: 400 con código para la UI. */
    @ExceptionHandler(VerificacionHumanaException.class)
    public ResponseEntity<ApiError> verificacionHumana(VerificacionHumanaException ex) {
        return ResponseEntity.badRequest()
                .body(new ApiError(ex.getMessage(), VerificacionHumanaException.CODIGO));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> datosInvalidos(MethodArgumentNotValidException ex) {
        Map<String, String> errores = new LinkedHashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            errores.putIfAbsent(error.getField(), mensajeDe(error));
        }
        return ResponseEntity.badRequest()
                .body(new ApiError("Datos inválidos", errores));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> solicitudIlegible() {
        return ResponseEntity.badRequest()
                .body(new ApiError("Solicitud inválida"));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiError> parametroInvalido() {
        return ResponseEntity.badRequest()
                .body(new ApiError("Solicitud inválida"));
    }

    /**
     * Red de seguridad para carreras de unicidad o integridad que no hayan sido traducidas antes
     * (los servicios validan y devuelven mensajes específicos). No se filtra el detalle de la BD.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiError> conflictoDeDatos(DataIntegrityViolationException ex) {
        log.warn("Conflicto de integridad de datos en la API: {}", ex.getMostSpecificCause().getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ApiError("No se pudo completar la operación por un conflicto con datos existentes"));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiError> recursoNoEncontrado() {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ApiError("Recurso no encontrado"));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiError> metodoNoPermitido() {
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .body(new ApiError("Método no permitido"));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> errorInesperado(Exception ex) {
        log.error("Error no controlado en la API", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ApiError("Error interno del servidor"));
    }

    private String mensajeDe(FieldError error) {
        String mensaje = error.getDefaultMessage();
        return mensaje == null || mensaje.isBlank() ? "Valor inválido" : mensaje;
    }
}
