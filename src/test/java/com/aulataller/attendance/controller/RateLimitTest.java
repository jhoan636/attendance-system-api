package com.aulataller.attendance.controller;

import com.aulataller.attendance.dto.attendance.AttendanceResponse;
import com.aulataller.attendance.dto.user.UserResponse;
import com.aulataller.attendance.service.AttendanceService;
import com.aulataller.attendance.service.CatalogService;
import com.aulataller.attendance.service.UserService;
import com.aulataller.attendance.web.ClientIpResolver;
import com.aulataller.attendance.web.RateLimiter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.net.URI;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Límite de peticiones por IP y grupo de ruta, con límites bajos para poder superarlos. */
@WebMvcTest
@Import({RateLimiter.class, ClientIpResolver.class})
@TestPropertySource(properties = {
        "app.rate-limit.user-lookup-per-minute=3",
        "app.rate-limit.user-registration-per-minute=2",
        "app.rate-limit.attendance-per-minute=2"
})
class RateLimitTest {

    private static final String ATTENDANCE = """
            {"nationalId":"1234567890","serviceTypeId":1,"estimatedHours":1,"authorization":true}""";
    private static final String USER = """
            {"nationalId":"1234567890","firstName":"Ana","lastName":"Pérez","email":"ana@correo.edu.co",
             "phone":"3001234567","campusId":1,"academicProgramId":2,"semester":3}""";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserService userService;
    @MockitoBean
    private AttendanceService attendanceService;
    @MockitoBean
    private CatalogService catalogService;

    @BeforeEach
    void setUp() {
        when(attendanceService.registerAttendance(any())).thenReturn(AttendanceResponse.builder()
                .sessionCode("A1B2C3D4E5F6")
                .build());
        when(userService.createUser(any())).thenReturn(UserResponse.builder().nationalId("1234567890").build());
    }

    @Test
    void alSuperarElLimiteDeConsultasResponde429ConFormatoApiErrorYCabeceras() throws Exception {
        when(userService.getByNationalId(anyString())).thenReturn(UserResponse.builder().nationalId("1").build());

        for (int i = 0; i < 3; i++) {
            mockMvc.perform(get("/api/users/find/123456").header("X-Real-IP", "203.0.113.1"))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(get("/api/users/find/123456")
                        .header("X-Real-IP", "203.0.113.1")
                        .header(HttpHeaders.ORIGIN, "https://kiosko.example"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "*"))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.error").value("Too Many Requests"))
                .andExpect(jsonPath("$.message").exists())
                .andExpect(jsonPath("$.path").value("/api/users/find/123456"));

        verify(userService, times(3)).getByNationalId(anyString());
    }

    @Test
    void elLimiteEsPorIp() throws Exception {
        when(userService.getByNationalId(anyString())).thenReturn(UserResponse.builder().nationalId("1").build());

        for (int i = 0; i < 3; i++) {
            mockMvc.perform(get("/api/users/find/123456").header("X-Forwarded-For", "203.0.113.2"));
        }
        mockMvc.perform(get("/api/users/find/123456").header("X-Forwarded-For", "203.0.113.2"))
                .andExpect(status().isTooManyRequests());
        mockMvc.perform(get("/api/users/find/123456").header("X-Forwarded-For", "203.0.113.3"))
                .andExpect(status().isOk());
    }

    @Test
    void cambiarXForwardedForNoSaltaElLimiteCuandoHayXRealIp() throws Exception {
        when(userService.getByNationalId(anyString())).thenReturn(UserResponse.builder().nationalId("1").build());

        for (int i = 0; i < 3; i++) {
            mockMvc.perform(get("/api/users/find/123456")
                            .header("X-Real-IP", "203.0.113.20")
                            .header("X-Forwarded-For", "198.51.100." + i))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(get("/api/users/find/123456")
                        .header("X-Real-IP", "203.0.113.20")
                        .header("X-Forwarded-For", "198.51.100.77, 198.51.100.78"))
                .andExpect(status().isTooManyRequests());
        // Otro cliente real (otra X-Real-IP) no hereda el bloqueo.
        mockMvc.perform(get("/api/users/find/123456")
                        .header("X-Real-IP", "203.0.113.21")
                        .header("X-Forwarded-For", "198.51.100.77"))
                .andExpect(status().isOk());
    }

    @Test
    void sinXRealIpElPrimerValorDeXForwardedForNoSaltaElLimite() throws Exception {
        when(userService.getByNationalId(anyString())).thenReturn(UserResponse.builder().nationalId("1").build());

        // El cliente inventa el primer valor; el proxy añade el último.
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(get("/api/users/find/123456")
                            .header("X-Forwarded-For", "198.51.100." + i + ", 203.0.113.30"))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(get("/api/users/find/123456").header("X-Forwarded-For", "198.51.100.200, 203.0.113.30"))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void headCuentaIgualQueGet() throws Exception {
        when(userService.getByNationalId(anyString())).thenReturn(UserResponse.builder().nationalId("1").build());

        for (int i = 0; i < 3; i++) {
            mockMvc.perform(head("/api/users/find/123456").header("X-Real-IP", "203.0.113.40"))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(head("/api/users/find/123456").header("X-Real-IP", "203.0.113.40"))
                .andExpect(status().isTooManyRequests());
        mockMvc.perform(get("/api/users/find/123456").header("X-Real-IP", "203.0.113.40"))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void elLimiteEsPorGrupoDeRuta() throws Exception {
        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/api/attendance").header("X-Forwarded-For", "203.0.113.4")
                            .contentType(MediaType.APPLICATION_JSON).content(ATTENDANCE))
                    .andExpect(status().isCreated());
        }
        mockMvc.perform(post("/api/attendance").header("X-Forwarded-For", "203.0.113.4")
                        .contentType(MediaType.APPLICATION_JSON).content(ATTENDANCE))
                .andExpect(status().isTooManyRequests());
        verify(attendanceService, times(2)).registerAttendance(any());

        // La misma IP todavía puede dar de alta usuarios: es otro grupo.
        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/api/users").header("X-Forwarded-For", "203.0.113.4")
                            .contentType(MediaType.APPLICATION_JSON).content(USER))
                    .andExpect(status().isCreated());
        }
        mockMvc.perform(post("/api/users").header("X-Forwarded-For", "203.0.113.4")
                        .contentType(MediaType.APPLICATION_JSON).content(USER))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void laRutaCodificadaNoEsquivaElLimite() throws Exception {
        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post(URI.create("/api/%61ttendance")).header("X-Forwarded-For", "203.0.113.6")
                    .contentType(MediaType.APPLICATION_JSON).content(ATTENDANCE));
        }
        mockMvc.perform(post("/api/attendance").header("X-Forwarded-For", "203.0.113.6")
                        .contentType(MediaType.APPLICATION_JSON).content(ATTENDANCE))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void catalogosYSaludNoTienenLimite() throws Exception {
        when(catalogService.getActiveCampuses()).thenReturn(List.of());

        for (int i = 0; i < 20; i++) {
            mockMvc.perform(get("/api/campuses").header("X-Forwarded-For", "203.0.113.5")).andExpect(status().isOk());
            mockMvc.perform(get("/api/health").header("X-Forwarded-For", "203.0.113.5")).andExpect(status().isOk());
        }
    }
}
