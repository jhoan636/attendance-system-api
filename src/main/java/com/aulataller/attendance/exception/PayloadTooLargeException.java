package com.aulataller.attendance.exception;

import org.springframework.http.HttpStatus;

public class PayloadTooLargeException extends ApiException {
    public PayloadTooLargeException() {
        super(HttpStatus.CONTENT_TOO_LARGE, "El cuerpo de la petición es demasiado grande");
    }
}
