package com.aulataller.attendance.dto.attendance;

import com.aulataller.attendance.entity.User;
import com.aulataller.attendance.entity.enums.Role;

/** Lo mínimo del usuario que acompaña a una asistencia; nunca la entidad completa. */
public record UserSummary(
        String nationalId,
        String fullName,
        Role role
) {
    public static UserSummary from(User user) {
        return new UserSummary(
                user.getNationalId(),
                user.getFirstName() + " " + user.getLastName(),
                user.getRole());
    }
}
