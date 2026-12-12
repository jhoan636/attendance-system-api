package com.aulataller.attendance.exception.user;

import com.aulataller.attendance.exception.BadRequestException;

public class InvalidUserDataException extends BadRequestException {
    public InvalidUserDataException(String message) {
        super(message);
    }
}
