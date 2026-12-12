package com.aulataller.attendance.controller;

import com.aulataller.attendance.dto.attendance.AttendanceRequest;
import com.aulataller.attendance.dto.attendance.AttendanceResponse;
import com.aulataller.attendance.service.AttendanceService;
import com.aulataller.attendance.web.LogMask;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@RestController
@RequestMapping("/api/attendance")
@RequiredArgsConstructor
public class AttendanceController {

    private final AttendanceService attendanceService;

    @PostMapping
    public ResponseEntity<AttendanceResponse> register(@Valid @RequestBody AttendanceRequest dto) {
        AttendanceResponse response = attendanceService.registerAttendance(dto);
        log.info("Asistencia registrada: documento {} sesión {}",
                LogMask.document(dto.getNationalId()), response.getSessionCode());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}
