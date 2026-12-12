package com.aulataller.attendance.service;

import com.aulataller.attendance.entity.RoleAccessCode;
import com.aulataller.attendance.entity.enums.Role;
import com.aulataller.attendance.exception.TooManyRequestsException;
import com.aulataller.attendance.exception.user.InvalidRoleAccessCodeException;
import com.aulataller.attendance.repository.RoleAccessCodeRepository;
import com.aulataller.attendance.web.RoleCodeAttemptGuard;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RoleResolutionServiceTest {

    @Mock
    private RoleAccessCodeRepository repository;
    @Mock
    private RoleCodeAttemptGuard attemptGuard;
    @InjectMocks
    private RoleResolutionService service;

    private void codeResolvesTo(String code, Role role) {
        RoleAccessCode accessCode = mock(RoleAccessCode.class);
        when(accessCode.getRole()).thenReturn(role);
        when(repository.findValidCode(eq(code), any(LocalDate.class))).thenReturn(Optional.of(accessCode));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void sinCodigoElRolEsEstudianteYNoSeConsultaNada(String code) {
        assertThat(service.resolveRole(code)).isEqualTo(Role.ESTUDIANTE);
        verifyNoInteractions(repository, attemptGuard);
    }

    @ParameterizedTest
    @EnumSource(Role.class)
    void codigoVigenteDevuelveSuRol(Role role) {
        codeResolvesTo("VALIDO", role);

        assertThat(service.resolveRole("VALIDO")).isEqualTo(role);
        verify(attemptGuard, never()).registerFailure();
    }

    @Test
    void codigoInvalidoOVencidoRegistraElIntentoFallido() {
        when(repository.findValidCode(eq("MALO"), any(LocalDate.class))).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.resolveRole("MALO"))
                .isInstanceOf(InvalidRoleAccessCodeException.class)
                .hasMessageNotContaining("MALO");
        verify(attemptGuard).registerFailure();
    }

    @Test
    void conLaIpBloqueadaUnCodigoInvalidoResponde429() {
        when(attemptGuard.blockedSeconds()).thenReturn(600L);
        when(repository.findValidCode(eq("MALO"), any(LocalDate.class))).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.resolveRole("MALO"))
                .isInstanceOfSatisfying(TooManyRequestsException.class,
                        ex -> assertThat(ex.getRetryAfterSeconds()).isEqualTo(600L));
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"PROFESOR", "MONITOR"})
    void conLaIpBloqueadaUnCodigoValidoConPrivilegioTambienResponde429(Role role) {
        when(attemptGuard.blockedSeconds()).thenReturn(600L);
        codeResolvesTo("VALIDO", role);

        assertThatThrownBy(() -> service.resolveRole("VALIDO")).isInstanceOf(TooManyRequestsException.class);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"INVITADO", "ESTUDIANTE"})
    void elBloqueoNoAfectaALosRolesSinPrivilegio(Role role) {
        codeResolvesTo("PUBLICO", role);

        assertThat(service.resolveRole("PUBLICO")).isEqualTo(role);
        // Ni siquiera se consulta el bloqueo de la IP.
        verifyNoInteractions(attemptGuard);
    }

    private void expiredCodeOf(String code, Role role) {
        RoleAccessCode accessCode = mock(RoleAccessCode.class);
        when(accessCode.getRole()).thenReturn(role);
        when(repository.findValidCode(eq(code), any(LocalDate.class))).thenReturn(Optional.empty());
        when(repository.findByCode(code)).thenReturn(Optional.of(accessCode));
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"INVITADO", "ESTUDIANTE"})
    void unCodigoVencidoDeRolAbiertoSeRechazaIgualPeroNoCuentaComoIntentoFallido(Role role) {
        // El kiosko envía el código de invitado sin que nadie lo teclee: si vence, no debe
        // bloquear los códigos de profesor y monitor de esa IP.
        expiredCodeOf("INV-VENCIDO", role);

        assertThatThrownBy(() -> service.resolveRole("INV-VENCIDO"))
                .isInstanceOf(InvalidRoleAccessCodeException.class)
                .hasMessage(new InvalidRoleAccessCodeException().getMessage());
        verifyNoInteractions(attemptGuard);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"PROFESOR", "MONITOR"})
    void unCodigoVencidoConPrivilegioSiCuentaComoIntentoFallido(Role role) {
        expiredCodeOf("PROF-VENCIDO", role);

        assertThatThrownBy(() -> service.resolveRole("PROF-VENCIDO"))
                .isInstanceOf(InvalidRoleAccessCodeException.class);
        verify(attemptGuard).registerFailure();
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"INVITADO", "ESTUDIANTE"})
    void rechazarUnAltaConCodigoDeRolAbiertoNoCuentaComoIntentoFallido(Role role) {
        assertThat(service.rejectAttempt(role)).isInstanceOf(InvalidRoleAccessCodeException.class);
        verifyNoInteractions(attemptGuard);
    }

    @ParameterizedTest
    @NullSource
    @EnumSource(value = Role.class, names = {"PROFESOR", "MONITOR"})
    void rechazarUnAltaConCodigoConPrivilegioODesconocidoCuenta(Role role) {
        assertThat(service.rejectAttempt(role)).isInstanceOf(InvalidRoleAccessCodeException.class);
        verify(attemptGuard).registerFailure();
    }
}
