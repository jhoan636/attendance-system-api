package com.aulataller.attendance.service;

import com.aulataller.attendance.dto.attendance.AttendanceRequest;
import com.aulataller.attendance.dto.attendance.AttendanceResponse;
import com.aulataller.attendance.entity.AccompanimentCourse;
import com.aulataller.attendance.entity.Attendance;
import com.aulataller.attendance.entity.ServiceType;
import com.aulataller.attendance.entity.User;
import com.aulataller.attendance.entity.enums.Role;
import com.aulataller.attendance.exception.attendance.AccompanimentCourseNotFoundException;
import com.aulataller.attendance.exception.attendance.ServiceTypeNotFoundException;
import com.aulataller.attendance.exception.user.UserNotFoundException;
import com.aulataller.attendance.repository.AccompanimentCourseRepository;
import com.aulataller.attendance.repository.AttendanceRepository;
import com.aulataller.attendance.repository.ServiceTypeRepository;
import com.aulataller.attendance.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AttendanceServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private ServiceTypeRepository serviceTypeRepository;
    @Mock
    private AccompanimentCourseRepository accompanimentCourseRepository;
    @Mock
    private AttendanceRepository attendanceRepository;
    @Mock
    private PlatformTransactionManager transactionManager;

    private AttendanceService attendanceService;
    private User user;
    private ServiceType serviceType;
    private AccompanimentCourse course;

    private AttendanceService serviceWithDedup(long dedupSeconds) {
        return new AttendanceService(userRepository, serviceTypeRepository, accompanimentCourseRepository,
                attendanceRepository, new TransactionTemplate(transactionManager), dedupSeconds);
    }

    @BeforeEach
    void setUp() {
        attendanceService = serviceWithDedup(60);
        user = User.builder()
                .id(42L)
                .nationalId("1234567890")
                .firstName("Ana")
                .lastName("Pérez")
                .email("ana@correo.edu.co")
                .phone("3001234567")
                .role(Role.MONITOR)
                .active(true)
                .build();
        serviceType = mock(ServiceType.class);
        when(serviceType.getName()).thenReturn("Monitoría");
        course = mock(AccompanimentCourse.class);
        when(course.getName()).thenReturn("Cálculo I");

        when(userRepository.findByNationalIdAndActiveTrue("1234567890")).thenReturn(Optional.of(user));
        when(serviceTypeRepository.findById(1L)).thenReturn(Optional.of(serviceType));
        when(accompanimentCourseRepository.findById(7L)).thenReturn(Optional.of(course));
        when(attendanceRepository.saveAndFlush(any(Attendance.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private static AttendanceRequest request(Long courseId, boolean authorization) {
        AttendanceRequest request = new AttendanceRequest();
        request.setNationalId("1234567890");
        request.setServiceTypeId(1L);
        request.setAccompanimentCourseId(courseId);
        request.setEstimatedHours(new BigDecimal("1.5"));
        request.setAuthorization(authorization);
        request.setComments("Repaso de derivadas");
        return request;
    }

    private Attendance savedAttendance() {
        ArgumentCaptor<Attendance> captor = ArgumentCaptor.forClass(Attendance.class);
        verify(attendanceRepository).saveAndFlush(captor.capture());
        return captor.getValue();
    }

    @Test
    void registraAsistenciaConCurso() {
        AttendanceResponse response = attendanceService.registerAttendance(request(7L, true));

        assertThat(response.getServiceType()).isEqualTo("Monitoría");
        assertThat(response.getAccompanimentCourse()).isEqualTo("Cálculo I");
        assertThat(response.getEstimatedHours()).isEqualByComparingTo("1.5");
        assertThat(response.getComments()).isEqualTo("Repaso de derivadas");
        assertThat(savedAttendance().getAccompanimentCourse()).isNotNull();
    }

    @Test
    void registraAsistenciaSinCurso() {
        AttendanceResponse response = attendanceService.registerAttendance(request(null, true));

        assertThat(response.getAccompanimentCourse()).isNull();
        assertThat(savedAttendance().getAccompanimentCourse()).isNull();
        verify(accompanimentCourseRepository, never()).findById(any());
    }

    @Test
    void elCodigoDeSesionDevueltoEsElQueSeGuarda() {
        AttendanceResponse response = attendanceService.registerAttendance(request(7L, true));

        assertThat(response.getSessionCode()).matches("[0-9A-F]{12}");
        assertThat(response.getSessionCode()).isEqualTo(savedAttendance().getSessionCode());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void laAutorizacionSeGuardaTalComoLlega(boolean authorization) {
        attendanceService.registerAttendance(request(7L, authorization));

        assertThat(savedAttendance().getAuthorization()).isEqualTo(authorization);
    }

    @Test
    void laRespuestaSoloLlevaUnResumenDelUsuario() {
        AttendanceResponse response = attendanceService.registerAttendance(request(7L, true));

        assertThat(response.getUser().nationalId()).isEqualTo("1234567890");
        assertThat(response.getUser().fullName()).isEqualTo("Ana Pérez");
        assertThat(response.getUser().role()).isEqualTo(Role.MONITOR);
    }

    @Test
    void usuarioInexistente() {
        AttendanceRequest request = request(7L, true);
        request.setNationalId("000000");

        assertThatThrownBy(() -> attendanceService.registerAttendance(request))
                .isInstanceOf(UserNotFoundException.class);
        verify(attendanceRepository, never()).saveAndFlush(any());
    }

    @Test
    void tipoDeServicioInexistente() {
        AttendanceRequest request = request(7L, true);
        request.setServiceTypeId(99L);

        assertThatThrownBy(() -> attendanceService.registerAttendance(request))
                .isInstanceOf(ServiceTypeNotFoundException.class);
        verify(attendanceRepository, never()).saveAndFlush(any());
    }

    @Test
    void cursoInexistente() {
        assertThatThrownBy(() -> attendanceService.registerAttendance(request(99L, true)))
                .isInstanceOf(AccompanimentCourseNotFoundException.class);
        verify(attendanceRepository, never()).saveAndFlush(any());
    }

    // ----- Reenvíos y dobles clics -----

    private static Attendance existing(String sessionCode, User user, ServiceType serviceType, AccompanimentCourse course) {
        return Attendance.builder()
                .sessionCode(sessionCode)
                .user(user)
                .serviceType(serviceType)
                .accompanimentCourse(course)
                .estimatedHours(new BigDecimal("1.50"))
                .authorization(true)
                .comments("Repaso de derivadas")
                .createdAt(Instant.now().minusSeconds(5))
                .build();
    }

    @Test
    void unaAsistenciaIgualRecienCreadaSeDevuelveEnVezDeCrearOtra() {
        when(attendanceRepository.findRecentWithCourse(eq(user), eq(serviceType), eq(course),
                eq(new BigDecimal("1.5")), any(Instant.class), any(Limit.class)))
                .thenReturn(List.of(existing("AAAAAAAAAAAA", user, serviceType, course)));

        AttendanceResponse response = attendanceService.registerAttendance(request(7L, true));

        assertThat(response.getSessionCode()).isEqualTo("AAAAAAAAAAAA");
        assertThat(response.getAccompanimentCourse()).isEqualTo("Cálculo I");
        verify(attendanceRepository, never()).saveAndFlush(any());
    }

    @Test
    void elReenvioSinCursoSeBuscaEntreLasAsistenciasSinCurso() {
        when(attendanceRepository.findRecentWithoutCourse(eq(user), eq(serviceType),
                eq(new BigDecimal("1.5")), any(Instant.class), any(Limit.class)))
                .thenReturn(List.of(existing("BBBBBBBBBBBB", user, serviceType, null)));

        AttendanceResponse response = attendanceService.registerAttendance(request(null, true));

        assertThat(response.getSessionCode()).isEqualTo("BBBBBBBBBBBB");
        assertThat(response.getAccompanimentCourse()).isNull();
        verify(attendanceRepository, never()).saveAndFlush(any());
        verify(attendanceRepository, never()).findRecentWithCourse(any(), any(), any(), any(), any(), any());
    }

    @Test
    void laBusquedaDeRepetidasBloqueaAlUsuarioYMiraSoloLaVentanaConfigurada() {
        Instant before = Instant.now();

        attendanceService.registerAttendance(request(7L, true));

        // Primero el bloqueo de la fila del usuario, después la búsqueda y por último el alta.
        InOrder order = inOrder(userRepository, attendanceRepository);
        order.verify(userRepository).lockById(42L);
        ArgumentCaptor<Instant> since = ArgumentCaptor.forClass(Instant.class);
        order.verify(attendanceRepository).findRecentWithCourse(eq(user), eq(serviceType), eq(course),
                eq(new BigDecimal("1.5")), since.capture(), eq(Limit.of(1)));
        order.verify(attendanceRepository).saveAndFlush(any(Attendance.class));
        assertThat(since.getValue()).isBetween(before.minusSeconds(60), Instant.now().minusSeconds(60));
    }

    @Test
    void sinAsistenciaRecienteIgualSeCreaUnaNueva() {
        // Otra distinta (otras horas, otro curso o más antigua) no aparece en la búsqueda.
        AttendanceResponse response = attendanceService.registerAttendance(request(7L, true));

        assertThat(response.getSessionCode()).isEqualTo(savedAttendance().getSessionCode());
    }

    @Test
    void conLaVentanaEnCeroNoSeBuscanRepetidasNiSeBloqueaAlUsuario() {
        attendanceService = serviceWithDedup(0);

        attendanceService.registerAttendance(request(7L, true));

        verify(userRepository, never()).lockById(any());
        verify(attendanceRepository, never()).findRecentWithCourse(any(), any(), any(), any(), any(), any());
        verify(attendanceRepository, never()).findRecentWithoutCourse(any(), any(), any(), any(), any());
        verify(attendanceRepository).saveAndFlush(any(Attendance.class));
    }

    // ----- Colisión del código de sesión -----

    private static DataIntegrityViolationException sessionCodeCollision() {
        return new DataIntegrityViolationException("could not execute statement", new RuntimeException(
                "ERROR: duplicate key value violates unique constraint \"uq_attendances_session_code\"\n"
                        + "  Detail: Key (session_code)=(AAAAAAAAAAAA) already exists."));
    }

    @Test
    void siElCodigoDeSesionChocaSeGeneraOtroYSeReintentaEnOtraTransaccion() {
        when(attendanceRepository.saveAndFlush(any(Attendance.class)))
                .thenThrow(sessionCodeCollision())
                .thenThrow(sessionCodeCollision())
                .thenAnswer(invocation -> invocation.getArgument(0));

        AttendanceResponse response = attendanceService.registerAttendance(request(7L, true));

        ArgumentCaptor<Attendance> captor = ArgumentCaptor.forClass(Attendance.class);
        verify(attendanceRepository, times(3)).saveAndFlush(captor.capture());
        List<String> codes = captor.getAllValues().stream().map(Attendance::getSessionCode).toList();
        assertThat(codes).doesNotHaveDuplicates();
        assertThat(response.getSessionCode()).isEqualTo(codes.get(2));
        // Una transacción por intento: las dos fallidas se deshacen y la tercera se confirma.
        verify(transactionManager, times(3)).getTransaction(any());
        verify(transactionManager, times(2)).rollback(any());
        verify(transactionManager, times(1)).commit(any());
    }

    @Test
    void trasAgotarLosReintentosLaColisionSePropagaComoErrorInesperado() {
        when(attendanceRepository.saveAndFlush(any(Attendance.class))).thenThrow(sessionCodeCollision());

        assertThatThrownBy(() -> attendanceService.registerAttendance(request(7L, true)))
                .isInstanceOf(DataIntegrityViolationException.class);
        verify(attendanceRepository, times(1 + AttendanceService.SESSION_CODE_RETRIES)).saveAndFlush(any());
    }

    @Test
    void otraViolacionDeIntegridadNoSeReintenta() {
        when(attendanceRepository.saveAndFlush(any(Attendance.class))).thenThrow(
                new DataIntegrityViolationException("could not execute statement", new RuntimeException(
                        "ERROR: insert or update on table \"attendances\" violates foreign key constraint "
                                + "\"fk_attendances_user\"")));

        assertThatThrownBy(() -> attendanceService.registerAttendance(request(7L, true)))
                .isInstanceOf(DataIntegrityViolationException.class);
        verify(attendanceRepository, times(1)).saveAndFlush(any());
    }
}
