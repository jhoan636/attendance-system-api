package com.aulataller.attendance.repository;

import com.aulataller.attendance.entity.AccompanimentCourse;
import com.aulataller.attendance.entity.Attendance;
import com.aulataller.attendance.entity.ServiceType;
import com.aulataller.attendance.entity.User;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public interface AttendanceRepository extends JpaRepository<Attendance, Long> {

    /** Asistencias iguales (usuario, servicio, curso y horas) creadas desde {@code since}. */
    @Query("""
                SELECT a FROM Attendance a
                WHERE a.user = :user
                  AND a.serviceType = :serviceType
                  AND a.accompanimentCourse = :course
                  AND a.estimatedHours = :hours
                  AND a.createdAt >= :since
                ORDER BY a.createdAt DESC
            """)
    List<Attendance> findRecentWithCourse(@Param("user") User user,
                                          @Param("serviceType") ServiceType serviceType,
                                          @Param("course") AccompanimentCourse course,
                                          @Param("hours") BigDecimal hours,
                                          @Param("since") Instant since,
                                          Limit limit);

    /** Igual que la anterior para asistencias sin curso de acompañamiento. */
    @Query("""
                SELECT a FROM Attendance a
                WHERE a.user = :user
                  AND a.serviceType = :serviceType
                  AND a.accompanimentCourse IS NULL
                  AND a.estimatedHours = :hours
                  AND a.createdAt >= :since
                ORDER BY a.createdAt DESC
            """)
    List<Attendance> findRecentWithoutCourse(@Param("user") User user,
                                             @Param("serviceType") ServiceType serviceType,
                                             @Param("hours") BigDecimal hours,
                                             @Param("since") Instant since,
                                             Limit limit);
}
