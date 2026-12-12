package com.aulataller.attendance.controller;

import com.aulataller.attendance.dto.common.NationalIdRules;
import com.aulataller.attendance.dto.user.CreateUserRequest;
import com.aulataller.attendance.dto.user.UserResponse;
import com.aulataller.attendance.service.UserService;
import com.aulataller.attendance.web.LogMask;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @GetMapping("/find/{nationalId}")
    public ResponseEntity<UserResponse> findUserByNationalId(
            @PathVariable
            @Pattern(regexp = NationalIdRules.EXISTING_PATTERN, message = NationalIdRules.EXISTING_MESSAGE)
            String nationalId) {
        log.debug("Consulta de usuario con documento {}", LogMask.document(nationalId));
        return ResponseEntity.ok(userService.getByNationalId(nationalId));
    }

    @PostMapping
    public ResponseEntity<UserResponse> registerUser(@Valid @RequestBody CreateUserRequest dto) {
        UserResponse response = userService.createUser(dto);
        log.info("Usuario registrado: documento {} rol {}", LogMask.document(dto.getNationalId()), response.getRole());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}
