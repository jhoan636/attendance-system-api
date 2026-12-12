package com.aulataller.attendance.exception;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

/**
 * Sustituye a la página de error de Spring Boot ({@code /error}) para que los errores que no
 * pasan por el {@link GlobalExceptionHandler} (los que resuelve el contenedor) salgan también
 * en formato {@link ApiError}. Llamada directamente responde 404, como cualquier ruta que no existe.
 */
@RestController
public class ApiErrorController implements ErrorController {

    @RequestMapping("${server.error.path:${error.path:/error}}")
    public ResponseEntity<ApiError> error(HttpServletRequest request) {
        Object code = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
        Object uri = request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI);

        HttpStatus status = code instanceof Integer value ? HttpStatus.resolve(value) : null;
        if (status == null || !status.isError()) {
            status = code == null ? HttpStatus.NOT_FOUND : HttpStatus.INTERNAL_SERVER_ERROR;
        }
        String message;
        if (status == HttpStatus.NOT_FOUND) {
            message = GlobalExceptionHandler.NOT_FOUND_MESSAGE;
        } else if (status.is4xxClientError()) {
            message = GlobalExceptionHandler.BAD_REQUEST_MESSAGE;
        } else {
            message = GlobalExceptionHandler.INTERNAL_ERROR_MESSAGE;
        }
        ApiError body = new ApiError(Instant.now(), status.value(), status.getReasonPhrase(), message,
                uri instanceof String path ? path : request.getRequestURI(), null);
        return ResponseEntity.status(status).body(body);
    }
}
