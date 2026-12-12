package com.aulataller.attendance.service;

import com.aulataller.attendance.dto.user.CreateUserRequest;
import com.aulataller.attendance.dto.user.UserResponse;
import com.aulataller.attendance.entity.AcademicProgram;
import com.aulataller.attendance.entity.Campus;
import com.aulataller.attendance.entity.User;
import com.aulataller.attendance.entity.enums.Role;
import com.aulataller.attendance.exception.user.EmailAlreadyRegisteredException;
import com.aulataller.attendance.exception.user.InvalidUserDataException;
import com.aulataller.attendance.exception.user.UserAlreadyExistsException;
import com.aulataller.attendance.exception.user.UserNotFoundException;
import com.aulataller.attendance.repository.AcademicProgramRepository;
import com.aulataller.attendance.repository.CampusRepository;
import com.aulataller.attendance.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final CampusRepository campusRepository;
    private final AcademicProgramRepository academicProgramRepository;
    private final RoleResolutionService roleResolutionService;

    @Transactional(readOnly = true)
    public UserResponse getByNationalId(String nationalId) {
        return userRepository.findByNationalIdAndActiveTrue(nationalId)
                .map(UserResponse::from)
                .orElseThrow(() -> new UserNotFoundException(nationalId));
    }

    @Transactional
    public UserResponse createUser(CreateUserRequest request) {
        // La sede es obligatoria para todos los roles: se valida antes de mirar el código de acceso.
        if (request.getCampusId() == null) {
            throw new InvalidUserDataException("La sede es obligatoria");
        }
        if (userRepository.existsByNationalId(request.getNationalId())) {
            throw new UserAlreadyExistsException(request.getNationalId());
        }
        if (userRepository.existsByEmail(request.getEmail())) {
            throw new EmailAlreadyRegisteredException();
        }

        Campus campus = campusRepository.findById(request.getCampusId())
                .orElseThrow(() -> new InvalidUserDataException("No se encontró el campus con ID: " + request.getCampusId()));

        AcademicProgram academicProgram = null;
        if (request.getAcademicProgramId() != null) {
            academicProgram = academicProgramRepository.findById(request.getAcademicProgramId())
                    .orElseThrow(() -> new InvalidUserDataException("No se encontró el programa académico con ID: " + request.getAcademicProgramId()));
        }

        // El rol se resuelve al final: todo lo que falle a partir de aquí con un código de
        // acceso responde lo mismo (ver resolveRole).
        Role resolvedRole = resolveRole(request);

        User user = User.builder()
                .nationalId(request.getNationalId())
                .firstName(request.getFirstName())
                .lastName(request.getLastName())
                .email(request.getEmail())
                .phone(request.getPhone())
                .campus(campus)
                .academicProgram(academicProgram)
                .semester(request.getSemester())
                .role(resolvedRole)
                .build();
        try {
            return UserResponse.from(userRepository.saveAndFlush(user));
        } catch (DataIntegrityViolationException ex) {
            // Dos altas simultáneas del mismo documento o correo: gana la primera.
            // Se reconoce la restricción por su nombre (V3) o por la columna que cita PostgreSQL.
            String detail = String.valueOf(ex.getMostSpecificCause().getMessage());
            if (detail.contains("uq_users_national_id") || detail.contains("(national_id)")) {
                throw new UserAlreadyExistsException(request.getNationalId());
            }
            if (detail.contains("uq_users_email") || detail.contains("(email)")) {
                throw new EmailAlreadyRegisteredException();
            }
            // Cualquier otra restricción es un error inesperado (500), no un duplicado.
            throw ex;
        }
    }

    /**
     * Resuelve el rol y comprueba los datos que ese rol exige. Cuando la petición trae código
     * de acceso, un código inválido y unos datos incompletos responden exactamente lo mismo,
     * para que la respuesta no revele si el código existe ni a qué rol corresponde.
     */
    private Role resolveRole(CreateUserRequest request) {
        Role role = roleResolutionService.resolveRole(request.getRoleAccessCode());
        if (hasRequiredFields(role, request)) {
            return role;
        }
        if (StringUtils.hasText(request.getRoleAccessCode())) {
            throw roleResolutionService.rejectAttempt(role);
        }
        throw new InvalidUserDataException("El Estudiante requiere: la sede, el programa académico y el semestre");
    }

    private static boolean hasRequiredFields(Role role, CreateUserRequest request) {
        boolean hasProgram = request.getAcademicProgramId() != null;
        boolean hasSemester = request.getSemester() != null;
        return switch (role) {
            case ESTUDIANTE, MONITOR -> hasProgram && hasSemester;
            case PROFESOR -> hasProgram;
            case INVITADO -> true;
        };
    }
}
