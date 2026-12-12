package com.aulataller.attendance.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Base de las excepciones de negocio: cada una lleva el código HTTP con el que se responde
 * y un mensaje pensado para mostrarse al usuario final.
 */
@Getter
public abstract class ApiException extends RuntimeException {

    private final HttpStatus status;

    protected ApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }
}
