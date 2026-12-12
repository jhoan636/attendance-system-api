package com.aulataller.attendance.service;

import com.aulataller.attendance.dto.attendance.AttendanceRequest;
import com.aulataller.attendance.dto.attendance.AttendanceResponse;
import com.aulataller.attendance.entity.AccompanimentCourse;
import com.aulataller.attendance.entity.Attendance;
import com.aulataller.attendance.entity.ServiceType;
import com.aulataller.attendance.entity.User;
import com.aulataller.attendance.exception.attendance.AccompanimentCourseNotFoundException;
import com.aulataller.attendance.exception.attendance.ServiceTypeNotFoundException;
import com.aulataller.attendance.exception.user.UserNotFoundException;
import com.aulataller.attendance.repository.AccompanimentCourseRepository;
import com.aulataller.attendance.repository.AttendanceRepository;
import com.aulataller.attendance.repository.ServiceTypeRepository;
import com.aulataller.attendance.repository.UserRepository;
import com.aulataller.attendance.web.LogMask;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
public class AttendanceService {

    /** Intentos adicionales si el código de sesión generado ya existe. */
    static final int SESSION_CODE_RETRIES = 3;

    private final UserRepository userRepository;
    private final ServiceTypeRepository serviceTypeRepository;
    private final AccompanimentCourseRepository accompanimentCourseRepository;
    private final AttendanceRepository attendanceRepository;
    private final TransactionTemplate transactionTemplate;
    private final long dedupSeconds;

    public AttendanceService(UserRepository userRepository,
                             ServiceTypeRepository serviceTypeRepository,
                             AccompanimentCourseRepository accompanimentCourseRepository,
                             AttendanceRepository attendanceRepository,
                             TransactionTemplate transactionTemplate,
                             @Value("${app.attendance.dedup-seconds:60}") long dedupSeconds) {
        this.userRepository = userRepository;
        this.serviceTypeRepository = serviceTypeRepository;
        this.accompanimentCourseRepository = accompanimentCourseRepository;
        this.attendanceRepository = attendanceRepository;
        this.transactionTemplate = transactionTemplate;
        this.dedupSeconds = dedupSeconds;
    }

    /**
     * Registra una asistencia. Cada intento corre en su propia transacción: si el código de
     * sesión generado choca con uno existente (restricción única), se descarta esa transacción
     * y se reintenta con un código nuevo.
     */
    public AttendanceResponse registerAttendance(AttendanceRequest request) {
        for (int attempt = 0; ; attempt++) {
            try {
                return transactionTemplate.execute(status -> registerInTransaction(request));
            } catch (DataIntegrityViolationException ex) {
                if (!isSessionCodeCollision(ex) || attempt >= SESSION_CODE_RETRIES) {
                    throw ex;
                }
                log.warn("El código de sesión generado ya existía; se genera otro (reintento {} de {})",
                        attempt + 1, SESSION_CODE_RETRIES);
            }
        }
    }

    private AttendanceResponse registerInTransaction(AttendanceRequest request) {
        User user = userRepository.findByNationalIdAndActiveTrue(request.getNationalId()).orElseThrow(() ->
                new UserNotFoundException(request.getNationalId()));

        ServiceType serviceType = serviceTypeRepository.findById(request.getServiceTypeId()).orElseThrow(() ->
                new ServiceTypeNotFoundException(request.getServiceTypeId()));

        AccompanimentCourse accompanimentCourse = null;
        if (request.getAccompanimentCourseId() != null) {
            accompanimentCourse = accompanimentCourseRepository.findById(request.getAccompanimentCourseId()).orElseThrow(() ->
                    new AccompanimentCourseNotFoundException(request.getAccompanimentCourseId()));
        }

        if (dedupSeconds > 0) {
            Attendance repeated = findRepeated(user, serviceType, accompanimentCourse, request);
            if (repeated != null) {
                log.info("Asistencia repetida (reenvío o doble clic) del documento {}: se devuelve la sesión {}",
                        LogMask.document(request.getNationalId()), repeated.getSessionCode());
                return AttendanceResponse.from(repeated);
            }
        }

        Attendance attendance = Attendance.builder()
                .sessionCode(generateSessionCode())
                .user(user)
                .accompanimentCourse(accompanimentCourse)
                .serviceType(serviceType)
                .estimatedHours(request.getEstimatedHours())
                .authorization(request.getAuthorization())
                .comments(request.getComments())
                .build();
        return AttendanceResponse.from(attendanceRepository.saveAndFlush(attendance));
    }

    /**
     * El navegador puede reenviar solo un POST cuando se corta la conexión, y hay dobles clics:
     * si la misma persona ya registró hace instantes una asistencia igual (servicio, curso y
     * horas), se devuelve esa en vez de crear otra. La fila del usuario se bloquea primero para
     * que dos peticiones simultáneas se atiendan una detrás de otra y la segunda vea la primera.
     */
    private Attendance findRepeated(User user, ServiceType serviceType, AccompanimentCourse course,
                                    AttendanceRequest request) {
        userRepository.lockById(user.getId());
        Instant since = Instant.now().minusSeconds(dedupSeconds);
        List<Attendance> recent = course != null
                ? attendanceRepository.findRecentWithCourse(user, serviceType, course,
                        request.getEstimatedHours(), since, Limit.of(1))
                : attendanceRepository.findRecentWithoutCourse(user, serviceType,
                        request.getEstimatedHours(), since, Limit.of(1));
        return recent.isEmpty() ? null : recent.get(0);
    }

    /** Se reconoce por el nombre de la restricción (V7) o por la columna que cita PostgreSQL. */
    private static boolean isSessionCodeCollision(DataIntegrityViolationException ex) {
        String detail = String.valueOf(ex.getMostSpecificCause().getMessage());
        return detail.contains("uq_attendances_session_code") || detail.contains("(session_code)");
    }

    private String generateSessionCode() {
        return UUID.randomUUID().toString()
                .replace("-", "")
                .substring(0, 12)
                .toUpperCase();
    }
}
