package com.aulataller.attendance.repository;

import com.aulataller.attendance.entity.User;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    /** Trae sede y programa en la misma consulta (antes eran tres). */
    @EntityGraph(attributePaths = {"campus", "academicProgram"})
    Optional<User> findByNationalIdAndActiveTrue(String nationalId);

    /**
     * Bloquea la fila del usuario hasta el final de la transacción. Sirve para poner en fila
     * las asistencias simultáneas de una misma persona (doble clic, reenvío del navegador).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u.id FROM User u WHERE u.id = :id")
    Long lockById(@Param("id") Long id);

    boolean existsByNationalId(String nationalId);

    boolean existsByEmail(String email);
}
