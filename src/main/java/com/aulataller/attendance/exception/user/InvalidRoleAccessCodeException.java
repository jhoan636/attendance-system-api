package com.aulataller.attendance.exception.user;

import com.aulataller.attendance.exception.BadRequestException;

/**
 * Respuesta única para cualquier alta con código de acceso que no se puede completar:
 * código inexistente, vencido o datos incompletos para el rol del código. El mensaje es
 * siempre el mismo para no revelar si el código existe ni a qué rol corresponde.
 */
public class InvalidRoleAccessCodeException extends BadRequestException {
    public InvalidRoleAccessCodeException() {
        super("Código de acceso inválido o vencido, o faltan datos obligatorios para el rol");
    }
}
