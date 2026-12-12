package com.aulataller.attendance.service;

import com.aulataller.attendance.dto.user.CreateUserRequest;
import com.aulataller.attendance.dto.user.UserResponse;
import com.aulataller.attendance.entity.AcademicProgram;
import com.aulataller.attendance.entity.Campus;
import com.aulataller.attendance.entity.User;
import com.aulataller.attendance.entity.enums.Role;
import com.aulataller.attendance.exception.user.EmailAlreadyRegisteredException;
import com.aulataller.attendance.exception.user.InvalidRoleAccessCodeException;
import com.aulataller.attendance.exception.user.InvalidUserDataException;
import com.aulataller.attendance.exception.user.UserAlreadyExistsException;
import com.aulataller.attendance.exception.user.UserNotFoundException;
import com.aulataller.attendance.repository.AcademicProgramRepository;
import com.aulataller.attendance.repository.CampusRepository;
import com.aulataller.attendance.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class UserServiceTest {

    private static final String CODE = "CODIGO-DE-PRUEBA";

    @Mock
    private UserRepository userRepository;
    @Mock
    private CampusRepository campusRepository;
    @Mock
    private AcademicProgramRepository academicProgramRepository;
    @Mock
    private RoleResolutionService roleResolutionService;
    @InjectMocks
    private UserService userService;

    @BeforeEach
    void setUp() {
        Campus campus = mock(Campus.class);
        when(campus.getName()).thenReturn("Sede Central");
        AcademicProgram program = mock(AcademicProgram.class);
        when(program.getName()).thenReturn("Ingeniería de Sistemas");

        when(campusRepository.findById(1L)).thenReturn(Optional.of(campus));
        when(academicProgramRepository.findById(2L)).thenReturn(Optional.of(program));
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(roleResolutionService.resolveRole(null)).thenReturn(Role.ESTUDIANTE);
        when(roleResolutionService.rejectAttempt(any())).thenReturn(new InvalidRoleAccessCodeException());
    }

    private static CreateUserRequest request(Long campusId, Long programId, Integer semester, String code) {
        CreateUserRequest request = new CreateUserRequest();
        request.setNationalId("1234567890");
        request.setFirstName("Ana");
        request.setLastName("Pérez");
        request.setEmail("ana@correo.edu.co");
        request.setPhone("3001234567");
        request.setCampusId(campusId);
        request.setAcademicProgramId(programId);
        request.setSemester(semester);
        request.setRoleAccessCode(code);
        return request;
    }

    private User savedUser() {
        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(captor.capture());
        return captor.getValue();
    }

    @Test
    void sinCodigoRegistraComoEstudiante() {
        UserResponse response = userService.createUser(request(1L, 2L, 3, null));

        assertThat(response.getRole()).isEqualTo(Role.ESTUDIANTE);
        assertThat(response.getFullName()).isEqualTo("Ana Pérez");
        assertThat(response.getCampus()).isEqualTo("Sede Central");
        assertThat(response.getAcademicProgram()).isEqualTo("Ingeniería de Sistemas");
        assertThat(response.getSemester()).isEqualTo(3);
        assertThat(savedUser().getNationalId()).isEqualTo("1234567890");
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"PROFESOR", "MONITOR", "INVITADO"})
    void conCodigoValidoAsignaElRolDelCodigo(Role role) {
        when(roleResolutionService.resolveRole(CODE)).thenReturn(role);

        UserResponse response = userService.createUser(request(1L, 2L, 5, CODE));

        assertThat(response.getRole()).isEqualTo(role);
        assertThat(savedUser().getRole()).isEqualTo(role);
    }

    @Test
    void profesorNoNecesitaSemestre() {
        when(roleResolutionService.resolveRole(CODE)).thenReturn(Role.PROFESOR);

        UserResponse response = userService.createUser(request(1L, 2L, null, CODE));

        assertThat(response.getRole()).isEqualTo(Role.PROFESOR);
        assertThat(response.getSemester()).isNull();
    }

    @Test
    void invitadoSinProgramaSeRegistraYLaRespuestaTraeNulos() {
        when(roleResolutionService.resolveRole(CODE)).thenReturn(Role.INVITADO);

        UserResponse response = userService.createUser(request(1L, null, null, CODE));

        assertThat(response.getRole()).isEqualTo(Role.INVITADO);
        assertThat(response.getCampus()).isEqualTo("Sede Central");
        assertThat(response.getAcademicProgram()).isNull();
        assertThat(response.getSemester()).isNull();
        assertThat(savedUser().getAcademicProgram()).isNull();
    }

    @Test
    void documentoDuplicadoEsConflicto() {
        when(userRepository.existsByNationalId("1234567890")).thenReturn(true);

        assertThatThrownBy(() -> userService.createUser(request(1L, 2L, 3, null)))
                .isInstanceOf(UserAlreadyExistsException.class);
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void correoDuplicadoEsConflictoYNoRepiteElCorreo() {
        when(userRepository.existsByEmail("ana@correo.edu.co")).thenReturn(true);

        assertThatThrownBy(() -> userService.createUser(request(1L, 2L, 3, null)))
                .isInstanceOf(EmailAlreadyRegisteredException.class)
                .hasMessageNotContaining("ana@correo.edu.co");
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void altaSimultaneaDelMismoDocumentoEsConflicto() {
        when(userRepository.saveAndFlush(any(User.class))).thenThrow(new DataIntegrityViolationException(
                "could not execute statement",
                new RuntimeException("ERROR: duplicate key value violates unique constraint \"uq_users_national_id\"")));

        assertThatThrownBy(() -> userService.createUser(request(1L, 2L, 3, null)))
                .isInstanceOf(UserAlreadyExistsException.class);
    }

    @Test
    void altaSimultaneaDelMismoCorreoEsConflicto() {
        when(userRepository.saveAndFlush(any(User.class))).thenThrow(new DataIntegrityViolationException(
                "could not execute statement",
                new RuntimeException("ERROR: duplicate key value violates unique constraint \"uq_users_email\"")));

        assertThatThrownBy(() -> userService.createUser(request(1L, 2L, 3, null)))
                .isInstanceOf(EmailAlreadyRegisteredException.class);
    }

    @Test
    void elDuplicadoEnCarreraSeReconoceTambienPorLaColumnaSiLaRestriccionTieneOtroNombre() {
        when(userRepository.saveAndFlush(any(User.class))).thenThrow(new DataIntegrityViolationException(
                "could not execute statement",
                new RuntimeException("ERROR: duplicate key value violates unique constraint \"users_email_key\"\n"
                        + "  Detail: Key (email)=(ana@correo.edu.co) already exists.")));

        assertThatThrownBy(() -> userService.createUser(request(1L, 2L, 3, null)))
                .isInstanceOf(EmailAlreadyRegisteredException.class);
    }

    @Test
    void otraViolacionDeIntegridadNoSeDisfrazaDeDuplicado() {
        DataIntegrityViolationException original = new DataIntegrityViolationException(
                "could not execute statement", new RuntimeException("otra restricción"));
        when(userRepository.saveAndFlush(any(User.class))).thenThrow(original);

        assertThatThrownBy(() -> userService.createUser(request(1L, 2L, 3, null))).isSameAs(original);
    }

    @Test
    void sinSedeEsDatoInvalidoYNoSeConsultaElCodigo() {
        assertThatThrownBy(() -> userService.createUser(request(null, 2L, 3, CODE)))
                .isInstanceOf(InvalidUserDataException.class)
                .hasMessage("La sede es obligatoria");
        verify(roleResolutionService, never()).resolveRole(any());
    }

    @Test
    void sedeInexistenteEsDatoInvalido() {
        assertThatThrownBy(() -> userService.createUser(request(99L, 2L, 3, null)))
                .isInstanceOf(InvalidUserDataException.class)
                .hasMessageContaining("99");
    }

    @Test
    void programaInexistenteEsDatoInvalido() {
        assertThatThrownBy(() -> userService.createUser(request(1L, 99L, 3, null)))
                .isInstanceOf(InvalidUserDataException.class)
                .hasMessageContaining("99");
    }

    @Test
    void estudianteSinSemestreRecibeUnMensajeClaro() {
        assertThatThrownBy(() -> userService.createUser(request(1L, 2L, null, null)))
                .isInstanceOf(InvalidUserDataException.class)
                .hasMessageContaining("semestre");
        verify(roleResolutionService, never()).rejectAttempt(any());
        verify(userRepository, never()).saveAndFlush(any());
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"PROFESOR", "MONITOR", "ESTUDIANTE"})
    void conCodigoValidoPeroDatosIncompletosRespondeIgualQueConCodigoInvalido(Role role) {
        when(roleResolutionService.resolveRole(CODE)).thenReturn(role);

        assertThatThrownBy(() -> userService.createUser(request(1L, null, null, CODE)))
                .isInstanceOf(InvalidRoleAccessCodeException.class)
                .hasMessage(new InvalidRoleAccessCodeException().getMessage());
        verify(roleResolutionService).rejectAttempt(role);
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void codigoInvalidoNoCreaElUsuario() {
        when(roleResolutionService.resolveRole(CODE)).thenThrow(new InvalidRoleAccessCodeException());

        assertThatThrownBy(() -> userService.createUser(request(1L, 2L, 3, CODE)))
                .isInstanceOf(InvalidRoleAccessCodeException.class);
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void consultaDeUsuarioInexistenteLanzaNoEncontrado() {
        when(userRepository.findByNationalIdAndActiveTrue("111111")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.getByNationalId("111111"))
                .isInstanceOf(UserNotFoundException.class);
    }

    @Test
    void consultaDeUsuarioSinSedeNiProgramaNoFalla() {
        User user = User.builder()
                .nationalId("222222")
                .firstName("Invitado")
                .lastName("Sin Programa")
                .email("invitado@correo.com")
                .phone("3000000000")
                .role(Role.INVITADO)
                .active(true)
                .build();
        when(userRepository.findByNationalIdAndActiveTrue("222222")).thenReturn(Optional.of(user));

        UserResponse response = userService.getByNationalId("222222");

        assertThat(response.getCampus()).isNull();
        assertThat(response.getAcademicProgram()).isNull();
        assertThat(response.getFullName()).isEqualTo("Invitado Sin Programa");
        assertThat(response.getRole()).isEqualTo(Role.INVITADO);
    }
}
