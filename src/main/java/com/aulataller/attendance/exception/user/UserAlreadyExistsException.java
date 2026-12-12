package com.aulataller.attendance.exception.user;

import com.aulataller.attendance.exception.ConflictException;

public class UserAlreadyExistsException extends ConflictException {

    public UserAlreadyExistsException(String nationalId) {
        super("No fue posible crear el usuario porque ya existe uno con el documento: " + nationalId);
    }
}
