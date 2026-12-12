package com.aulataller.attendance.service;

import com.aulataller.attendance.entity.RoleAccessCode;
import com.aulataller.attendance.entity.enums.Role;
import com.aulataller.attendance.exception.TooManyRequestsException;
import com.aulataller.attendance.exception.user.InvalidRoleAccessCodeException;
import com.aulataller.attendance.repository.RoleAccessCodeRepository;
import com.aulataller.attendance.web.RoleCodeAttemptGuard;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class RoleResolutionService {

    private static final String BLOCKED_MESSAGE =
            "Demasiados intentos con códigos de acceso. Intente de nuevo más tarde.";

    private final RoleAccessCodeRepository repository;
    private final RoleCodeAttemptGuard attemptGuard;

    /**
     * Sin código el rol es ESTUDIANTE. Con código, el rol del código si está vigente.
     * <p>
     * Tras demasiados intentos fallidos desde una IP se rechazan los códigos de esa IP durante
     * la ventana configurada. Los roles sin privilegio (ESTUDIANTE e INVITADO, cuyo código es
     * público y lo envía el kiosko sin que nadie lo teclee) quedan fuera: ni se bloquean ni
     * suman intentos fallidos, aunque el código haya vencido, para no dejar sin registro al
     * resto de personas que comparten la IP del kiosko.
     */
    public Role resolveRole(String roleAccessCode) {
        if (roleAccessCode == null || roleAccessCode.isBlank()) {
            return Role.ESTUDIANTE;
        }

        Optional<Role> validRole = repository.findValidCode(roleAccessCode, LocalDate.now())
                .map(RoleAccessCode::getRole);
        if (validRole.filter(RoleResolutionService::isOpenRole).isPresent()) {
            return validRole.get();
        }

        if (validRole.isEmpty() && isExpiredOpenCode(roleAccessCode)) {
            // Misma respuesta que cualquier código inválido, pero sin contar como intento fallido.
            log.warn("Alta rechazada: el código de acceso de un rol abierto (invitado o estudiante) "
                    + "está vencido o inactivo; revise la tabla role_access_codes");
            throw new InvalidRoleAccessCodeException();
        }

        long blockedSeconds = attemptGuard.blockedSeconds();
        if (blockedSeconds > 0) {
            throw new TooManyRequestsException(BLOCKED_MESSAGE, blockedSeconds);
        }
        return validRole.orElseThrow(() -> rejectAttempt(null));
    }

    /**
     * Rechaza un alta con código de acceso con la respuesta única (código inválido, vencido o
     * datos incompletos para el rol). Cuenta como intento fallido salvo que el código sea de un
     * rol abierto. No se registra el código probado.
     *
     * @param role rol del código si era válido; {@code null} si no lo era
     */
    public InvalidRoleAccessCodeException rejectAttempt(Role role) {
        if (!isOpenRole(role)) {
            attemptGuard.registerFailure();
        }
        log.warn("Alta rechazada: código de acceso inválido, vencido o con datos incompletos");
        return new InvalidRoleAccessCodeException();
    }

    private boolean isExpiredOpenCode(String roleAccessCode) {
        return repository.findByCode(roleAccessCode)
                .map(RoleAccessCode::getRole)
                .filter(RoleResolutionService::isOpenRole)
                .isPresent();
    }

    private static boolean isOpenRole(Role role) {
        return role == Role.ESTUDIANTE || role == Role.INVITADO;
    }
}
