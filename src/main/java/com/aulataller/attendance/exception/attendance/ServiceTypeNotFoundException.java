package com.aulataller.attendance.exception.attendance;

import com.aulataller.attendance.exception.ResourceNotFoundException;

public class ServiceTypeNotFoundException extends ResourceNotFoundException {
    public ServiceTypeNotFoundException(Long id) {
        super("No se encontró el tipo de servicio con ID: " + id);
    }
}
