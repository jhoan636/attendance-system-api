package com.aulataller.attendance.exception.user;

import com.aulataller.attendance.exception.ResourceNotFoundException;

public class UserNotFoundException extends ResourceNotFoundException {
    public UserNotFoundException(String nationalId) {
        super("No se encontró el usuario con el documento: " + nationalId);
    }
}
