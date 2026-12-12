package com.aulataller.attendance.exception.user;

import com.aulataller.attendance.exception.ConflictException;

public class EmailAlreadyRegisteredException extends ConflictException {

    public EmailAlreadyRegisteredException() {
        super("El correo ya se encuentra registrado");
    }
}
