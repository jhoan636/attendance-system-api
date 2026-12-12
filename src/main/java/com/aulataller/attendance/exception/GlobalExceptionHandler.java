package com.aulataller.attendance.exception;

import com.aulataller.attendance.web.LimitedBodyRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.validation.FieldError;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Traduce cualquier error a {@link ApiError}. Al cliente solo le llegan mensajes fijos o los
 * mensajes de negocio de {@link ApiException}; nunca el texto de una excepción interna.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    static final String VALIDATION_MESSAGE = "La validación falló";
    static final String INTERNAL_ERROR_MESSAGE = "Error interno. Contacte al administrador.";
    static final String NOT_FOUND_MESSAGE = "Recurso no encontrado";
    static final String BAD_REQUEST_MESSAGE = "La petición no es válida";

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiError> handleApiException(ApiException ex, HttpServletRequest request) {
        HttpHeaders headers = new HttpHeaders();
        if (ex instanceof TooManyRequestsException tooMany) {
            headers.set(HttpHeaders.RETRY_AFTER, String.valueOf(tooMany.getRetryAfterSeconds()));
        }
        return respond(ex.getStatus(), ex.getMessage(), request, null, headers);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException ex, HttpServletRequest request) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (FieldError fe : ex.getBindingResult().getFieldErrors()) {
            fieldErrors.putIfAbsent(fe.getField(), fe.getDefaultMessage());
        }
        return respond(HttpStatus.BAD_REQUEST, VALIDATION_MESSAGE, request, fieldErrors);
    }

    /** Validación de parámetros sueltos del controlador (por ejemplo el documento en la ruta). */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ApiError> handleParameterValidation(HandlerMethodValidationException ex,
                                                              HttpServletRequest request) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        ex.getParameterValidationResults().forEach(result -> {
            String name = result.getMethodParameter().getParameterName();
            result.getResolvableErrors().stream().findFirst().ifPresent(error ->
                    fieldErrors.putIfAbsent(name != null ? name : "parametro", error.getDefaultMessage()));
        });
        return respond(HttpStatus.BAD_REQUEST, VALIDATION_MESSAGE, request, fieldErrors);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiError> handleConstraintViolation(ConstraintViolationException ex,
                                                              HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, VALIDATION_MESSAGE, request, null);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleUnreadableBody(HttpMessageNotReadableException ex,
                                                         HttpServletRequest request) {
        if (LimitedBodyRequest.isLimitExceeded(ex)) {
            return handleApiException(new PayloadTooLargeException(), request);
        }
        return respond(HttpStatus.BAD_REQUEST, "El cuerpo de la petición no es un JSON válido", request, null);
    }

    /**
     * No se pudo abrir la transacción (base de datos caída o despertando). No se llegó a escribir
     * nada, así que el cliente puede reintentar: 503 en lugar de 500.
     */
    @ExceptionHandler(CannotCreateTransactionException.class)
    public ResponseEntity<ApiError> handleDatabaseUnavailable(CannotCreateTransactionException ex,
                                                              HttpServletRequest request) {
        log.error("Base de datos no disponible en {} {}: {}", request.getMethod(), request.getRequestURI(),
                ex.getMostSpecificCause().getMessage());
        return respond(HttpStatus.SERVICE_UNAVAILABLE,
                "Servicio temporalmente no disponible. Intente de nuevo en unos segundos.", request, null);
    }

    @ExceptionHandler({NoResourceFoundException.class, NoHandlerFoundException.class})
    public ResponseEntity<ApiError> handleRouteNotFound(Exception ex, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, NOT_FOUND_MESSAGE, request, null);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiError> handleMethodNotAllowed(HttpRequestMethodNotSupportedException ex,
                                                           HttpServletRequest request) {
        return respond(HttpStatus.METHOD_NOT_ALLOWED, "Método no permitido", request, null, ex.getHeaders());
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiError> handleUnsupportedMediaType(HttpMediaTypeNotSupportedException ex,
                                                               HttpServletRequest request) {
        return respond(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Tipo de contenido no soportado", request, null);
    }

    /**
     * Todo lo demás. Aquí cae también una violación de restricciones de la base que los
     * servicios no reconocen como duplicado de documento o correo: es un error inesperado y se
     * responde 500, no 409.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleGenericException(Exception ex, HttpServletRequest request) {
        // Resto de errores estándar de Spring MVC (parámetro con tipo inválido, cabecera Accept
        // no soportada...): ya traen su código HTTP y no son fallos del servidor.
        if (ex instanceof ErrorResponse errorResponse && errorResponse.getStatusCode().is4xxClientError()) {
            return respond(errorResponse.getStatusCode(), BAD_REQUEST_MESSAGE, request, null);
        }
        log.error("Error no controlado en {} {}", request.getMethod(), request.getRequestURI(), ex);
        return respond(HttpStatus.INTERNAL_SERVER_ERROR, INTERNAL_ERROR_MESSAGE, request, null);
    }

    private ResponseEntity<ApiError> respond(HttpStatusCode status, String message, HttpServletRequest request,
                                             Map<String, String> fieldErrors) {
        return respond(status, message, request, fieldErrors, HttpHeaders.EMPTY);
    }

    private ResponseEntity<ApiError> respond(HttpStatusCode status, String message, HttpServletRequest request,
                                             Map<String, String> fieldErrors, HttpHeaders headers) {
        HttpStatus resolved = HttpStatus.resolve(status.value());
        ApiError body = new ApiError(
                Instant.now(),
                status.value(),
                resolved != null ? resolved.getReasonPhrase() : "Error",
                message,
                request.getRequestURI(),
                fieldErrors
        );
        return ResponseEntity.status(status).headers(headers).body(body);
    }
}
