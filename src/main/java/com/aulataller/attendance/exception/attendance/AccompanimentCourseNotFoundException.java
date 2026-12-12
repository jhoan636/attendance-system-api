package com.aulataller.attendance.exception.attendance;

import com.aulataller.attendance.exception.ResourceNotFoundException;

public class AccompanimentCourseNotFoundException extends ResourceNotFoundException {
    public AccompanimentCourseNotFoundException(Long id) {
        super("No se encontró la asignatura de acompañamiento con ID: " + id);
    }
}
