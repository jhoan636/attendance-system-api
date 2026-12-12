package com.aulataller.attendance.controller;

import com.aulataller.attendance.dto.attendance.AttendanceRequest;
import com.aulataller.attendance.dto.attendance.AttendanceResponse;
import com.aulataller.attendance.dto.attendance.UserSummary;
import com.aulataller.attendance.dto.common.IdNameDto;
import com.aulataller.attendance.dto.user.CreateUserRequest;
import com.aulataller.attendance.dto.user.UserResponse;
import com.aulataller.attendance.entity.enums.Role;
import com.aulataller.attendance.exception.attendance.ServiceTypeNotFoundException;
import com.aulataller.attendance.exception.user.InvalidRoleAccessCodeException;
import com.aulataller.attendance.exception.user.UserAlreadyExistsException;
import com.aulataller.attendance.exception.user.UserNotFoundException;
import com.aulataller.attendance.service.AttendanceService;
import com.aulataller.attendance.service.CatalogService;
import com.aulataller.attendance.service.UserService;
import com.aulataller.attendance.web.ClientIpResolver;
import com.aulataller.attendance.web.RateLimiter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.CannotCreateTransactionException;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contrato HTTP: formato de error, códigos de estado, validación, CORS y cabeceras.
 * No necesita base de datos (servicios simulados).
 */
@WebMvcTest
@Import({RateLimiter.class, ClientIpResolver.class})
class ApiControllerTest {

    private static final String VALID_USER = """
            {"nationalId":"1234567890","firstName":"Ana","lastName":"Pérez","email":"ana@correo.edu.co",
             "phone":"3001234567","campusId":1,"academicProgramId":2,"semester":3}""";

    private static final String VALID_ATTENDANCE = """
            {"nationalId":"1234567890","serviceTypeId":1,"accompanimentCourseId":7,"estimatedHours":1.5,
             "authorization":false,"comments":"Repaso"}""";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserService userService;
    @MockitoBean
    private AttendanceService attendanceService;
    @MockitoBean
    private CatalogService catalogService;

    private static UserResponse guestWithoutProgram() {
        return UserResponse.builder()
                .nationalId("1234567890")
                .fullName("Ana Pérez")
                .email("ana@correo.edu.co")
                .phone("3001234567")
                .campus("Sede Central")
                .role(Role.INVITADO)
                .active(true)
                .createdAt(LocalDateTime.of(2026, 12, 11, 10, 0))
                .build();
    }

    private static AttendanceResponse attendanceResponse() {
        return AttendanceResponse.builder()
                .sessionCode("A1B2C3D4E5F6")
                .user(new UserSummary("1234567890", "Ana Pérez", Role.MONITOR))
                .serviceType("Monitoría")
                .estimatedHours(new BigDecimal("1.5"))
                .comments("Repaso")
                .createdAt(Instant.parse("2026-12-11T15:00:00Z"))
                .build();
    }

    // ---------- Usuarios ----------

    @Test
    void consultaDevuelveElUsuarioConElRolEnMayusculasYNulosTolerados() throws Exception {
        when(userService.getByNationalId("1234567890")).thenReturn(guestWithoutProgram());

        mockMvc.perform(get("/api/users/find/1234567890"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nationalId").value("1234567890"))
                .andExpect(jsonPath("$.fullName").value("Ana Pérez"))
                .andExpect(jsonPath("$.role").value("INVITADO"))
                .andExpect(jsonPath("$.campus").value("Sede Central"))
                .andExpect(jsonPath("$.academicProgram").value(nullValue()))
                .andExpect(jsonPath("$.semester").value(nullValue()))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.createdAt").exists());
    }

    @Test
    void usuarioInexistenteResponde404ConFormatoApiError() throws Exception {
        when(userService.getByNationalId("999999")).thenThrow(new UserNotFoundException("999999"));

        mockMvc.perform(get("/api/users/find/999999"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message").value(containsString("999999")))
                .andExpect(jsonPath("$.path").value("/api/users/find/999999"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"123456789012345678901", "12345%3Cscript%3E", "abc%0Adef"})
    void consultaConDocumentoDeFormatoInvalidoResponde400(String nationalId) throws Exception {
        mockMvc.perform(get(URI.create("/api/users/find/" + nationalId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.fieldErrors.nationalId").exists());
        verifyNoInteractions(userService);
    }

    @Test
    void consultaAceptaDocumentosAntiguosQueNoSonSoloDigitos() throws Exception {
        when(userService.getByNationalId("AB-123.4")).thenReturn(guestWithoutProgram());

        mockMvc.perform(get("/api/users/find/AB-123.4")).andExpect(status().isOk());
    }

    @Test
    void altaValidaResponde201() throws Exception {
        when(userService.createUser(any(CreateUserRequest.class))).thenReturn(guestWithoutProgram());

        mockMvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON).content(VALID_USER))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.nationalId").value("1234567890"))
                .andExpect(jsonPath("$.role").value("INVITADO"));
    }

    @Test
    void altaConDatosInvalidosResponde400ConFieldErrors() throws Exception {
        String body = """
                {"nationalId":"12ab","firstName":"","lastName":"%s","email":"no-es-correo",
                 "phone":"300 123 45 67 ext. 1234567","semester":11,"roleAccessCode":"%s"}"""
                .formatted("x".repeat(101), "c".repeat(51));

        mockMvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("La validación falló"))
                .andExpect(jsonPath("$.path").value("/api/users"))
                .andExpect(jsonPath("$.fieldErrors", aMapWithSize(7)))
                .andExpect(jsonPath("$.fieldErrors.nationalId").value("El documento debe tener entre 6 y 12 dígitos"))
                .andExpect(jsonPath("$.fieldErrors.firstName").exists())
                .andExpect(jsonPath("$.fieldErrors.lastName").exists())
                .andExpect(jsonPath("$.fieldErrors.email").exists())
                .andExpect(jsonPath("$.fieldErrors.phone").exists())
                .andExpect(jsonPath("$.fieldErrors.semester").exists())
                .andExpect(jsonPath("$.fieldErrors.roleAccessCode").exists());
        verifyNoInteractions(userService);
    }

    @Test
    void altaAceptaLoQueElKioskoActualDejaPasar() throws Exception {
        when(userService.createUser(any(CreateUserRequest.class))).thenReturn(guestWithoutProgram());
        // Documento de 6 y de 12 dígitos, teléfono con separadores e invitado sin programa.
        for (String nationalId : List.of("123456", "123456789012")) {
            String body = """
                    {"nationalId":"%s","firstName":"Ana","lastName":"Pérez","email":"ana@correo.edu.co",
                     "phone":"+57 (300) 123-45-67","campusId":1,"roleAccessCode":"INV-2026"}""".formatted(nationalId);

            mockMvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isCreated());
        }
    }

    @Test
    void duplicadoResponde409() throws Exception {
        when(userService.createUser(any(CreateUserRequest.class)))
                .thenThrow(new UserAlreadyExistsException("1234567890"));

        mockMvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON).content(VALID_USER))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.message").value(containsString("ya existe")));
    }

    @Test
    void codigoDeRolInvalidoResponde400ConMensajeUnico() throws Exception {
        when(userService.createUser(any(CreateUserRequest.class))).thenThrow(new InvalidRoleAccessCodeException());

        mockMvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON).content(VALID_USER))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(new InvalidRoleAccessCodeException().getMessage()));
    }

    @Test
    void unaViolacionDeIntegridadNoPrevistaEsUn500YNoUnDuplicado() throws Exception {
        // Los duplicados de documento y correo los traduce UserService a su 409; cualquier otra
        // restricción que llegue hasta aquí es un error inesperado.
        when(attendanceService.registerAttendance(any(AttendanceRequest.class))).thenThrow(
                new DataIntegrityViolationException("could not execute statement [ERROR: null value in column "
                        + "\"user_id\" violates not-null constraint] [insert into attendances (user_id) values (?)]"));

        mockMvc.perform(post("/api/attendance").contentType(MediaType.APPLICATION_JSON).content(VALID_ATTENDANCE))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.message").value("Error interno. Contacte al administrador."))
                .andExpect(content().string(not(containsString("insert"))))
                .andExpect(content().string(not(containsString("user_id"))));
    }

    @Test
    void laRutaDeErrorDelContenedorTambienUsaElFormatoApiError() throws Exception {
        // Llamada directa: no hay error en curso, es una ruta que no existe.
        mockMvc.perform(get("/error"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Recurso no encontrado"))
                .andExpect(jsonPath("$.path").value("/error"));

        // Reenvío del contenedor con un error ya decidido.
        mockMvc.perform(get("/error")
                        .requestAttr("jakarta.servlet.error.status_code", 500)
                        .requestAttr("jakarta.servlet.error.request_uri", "/api/attendance")
                        .requestAttr("jakarta.servlet.error.message", "detalle interno"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.error").value("Internal Server Error"))
                .andExpect(jsonPath("$.message").value("Error interno. Contacte al administrador."))
                .andExpect(jsonPath("$.path").value("/api/attendance"))
                .andExpect(content().string(not(containsString("detalle interno"))));

        mockMvc.perform(get("/error").requestAttr("jakarta.servlet.error.status_code", 400))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("La petición no es válida"));
    }

    @Test
    void lasRespuestasDeLaApiLlevanContentLengthParaQueElUmbralDeCompresionFuncione() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(header().exists(HttpHeaders.CONTENT_LENGTH))
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(get("/api/no-existe"))
                .andExpect(status().isNotFound())
                .andExpect(header().exists(HttpHeaders.CONTENT_LENGTH))
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void errorInesperadoResponde500ConMensajeFijo() throws Exception {
        when(userService.createUser(any(CreateUserRequest.class)))
                .thenThrow(new IllegalStateException("detalle interno com.aulataller.attendance.entity.User"));

        mockMvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON).content(VALID_USER))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.message").value("Error interno. Contacte al administrador."))
                .andExpect(content().string(not(containsString("detalle interno"))));
    }

    @Test
    void baseDeDatosNoDisponibleResponde503ParaQueElClientePuedaReintentar() throws Exception {
        when(userService.getByNationalId("1234567890")).thenThrow(new CannotCreateTransactionException(
                "Could not open JPA EntityManager for transaction", new RuntimeException("Connection refused")));

        mockMvc.perform(get("/api/users/find/1234567890"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.message").value(not(containsString("Connection refused"))));
    }

    @Test
    void jsonIlegibleResponde400() throws Exception {
        mockMvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON).content("{\"nationalId\": "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("El cuerpo de la petición no es un JSON válido"));
    }

    @Test
    void tipoDeDatoEquivocadoEnElJsonResponde400() throws Exception {
        mockMvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_USER.replace("\"campusId\":1", "\"campusId\":\"abc\"")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void cuerpoDeMasDe16KbResponde413() throws Exception {
        String body = VALID_ATTENDANCE.replace("Repaso", "x".repeat(17_000));

        mockMvc.perform(post("/api/attendance").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().is(413))
                .andExpect(jsonPath("$.status").value(413))
                .andExpect(jsonPath("$.message").exists());
        verifyNoInteractions(attendanceService);
    }

    // ---------- Rutas y métodos ----------

    @ParameterizedTest
    @ValueSource(strings = {"/api/no-existe", "/actuator/health", "/.env", "/swagger-ui.html", "/v3/api-docs", "/"})
    void rutaInexistenteResponde404ConFormatoApiError(String path) throws Exception {
        mockMvc.perform(get(path))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message").value("Recurso no encontrado"))
                .andExpect(jsonPath("$.path").value(path));
    }

    @Test
    void metodoNoPermitidoResponde405() throws Exception {
        mockMvc.perform(put("/api/attendance").contentType(MediaType.APPLICATION_JSON).content(VALID_ATTENDANCE))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.status").value(405));
        mockMvc.perform(get("/api/users"))
                .andExpect(status().isMethodNotAllowed());
    }

    @Test
    void tipoDeContenidoNoSoportadoResponde415() throws Exception {
        mockMvc.perform(post("/api/attendance").contentType(MediaType.TEXT_PLAIN).content("hola"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.status").value(415));
    }

    // ---------- Asistencia ----------

    @Test
    void asistenciaValidaResponde201ConElCodigoDeSesionYSoloUnResumenDelUsuario() throws Exception {
        when(attendanceService.registerAttendance(any(AttendanceRequest.class))).thenReturn(attendanceResponse());

        mockMvc.perform(post("/api/attendance").contentType(MediaType.APPLICATION_JSON).content(VALID_ATTENDANCE))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sessionCode").value("A1B2C3D4E5F6"))
                .andExpect(jsonPath("$.serviceType").value("Monitoría"))
                .andExpect(jsonPath("$.accompanimentCourse").value(nullValue()))
                .andExpect(jsonPath("$.estimatedHours").value(1.5))
                .andExpect(jsonPath("$.comments").value("Repaso"))
                .andExpect(jsonPath("$.createdAt").value("2026-12-11T15:00:00Z"))
                .andExpect(jsonPath("$.user", aMapWithSize(3)))
                .andExpect(jsonPath("$.user.nationalId").value("1234567890"))
                .andExpect(jsonPath("$.user.fullName").value("Ana Pérez"))
                .andExpect(jsonPath("$.user.role").value("MONITOR"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "24.5", "1.234", "100", "\"abc\""})
    void horasFueraDeRangoResponden400(String hours) throws Exception {
        mockMvc.perform(post("/api/attendance").contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_ATTENDANCE.replace("1.5", hours)))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(attendanceService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.5", "1", "2.25", "24", "24.0"})
    void horasValidasSeAceptan(String hours) throws Exception {
        when(attendanceService.registerAttendance(any(AttendanceRequest.class))).thenReturn(attendanceResponse());

        mockMvc.perform(post("/api/attendance").contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_ATTENDANCE.replace("1.5", hours)))
                .andExpect(status().isCreated());
    }

    @Test
    void asistenciaSinCamposObligatoriosResponde400ConFieldErrors() throws Exception {
        mockMvc.perform(post("/api/attendance").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comments\":\"" + "x".repeat(1001) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.nationalId").exists())
                .andExpect(jsonPath("$.fieldErrors.serviceTypeId").exists())
                .andExpect(jsonPath("$.fieldErrors.estimatedHours").exists())
                .andExpect(jsonPath("$.fieldErrors.authorization").exists())
                .andExpect(jsonPath("$.fieldErrors.comments").exists());
    }

    @Test
    void tipoDeServicioInexistenteResponde404() throws Exception {
        when(attendanceService.registerAttendance(any(AttendanceRequest.class)))
                .thenThrow(new ServiceTypeNotFoundException(99L));

        mockMvc.perform(post("/api/attendance").contentType(MediaType.APPLICATION_JSON).content(VALID_ATTENDANCE))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    // ---------- Catálogos, salud y CORS ----------

    @ParameterizedTest
    @ValueSource(strings = {"/api/campuses", "/api/academic-programs", "/api/service-types", "/api/accompaniment-courses"})
    void catalogosDevuelvenIdYNombreYSePuedenCachear(String path) throws Exception {
        List<IdNameDto> items = List.of(new IdNameDto(1L, "Uno"), new IdNameDto(2L, "Dos"));
        when(catalogService.getActiveCampuses()).thenReturn(items);
        when(catalogService.getActivePrograms()).thenReturn(items);
        when(catalogService.getActiveServiceTypes()).thenReturn(items);
        when(catalogService.getActiveCourses()).thenReturn(items);

        mockMvc.perform(get(path))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "public, max-age=300"))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0]", aMapWithSize(2)))
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].name").value("Uno"));
    }

    @Test
    void saludRespondeSinTocarServicios() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
        verifyNoInteractions(userService, attendanceService, catalogService);
    }

    @Test
    void corsPermiteCualquierOrigenPorDefecto() throws Exception {
        mockMvc.perform(get("/api/health").header(HttpHeaders.ORIGIN, "https://kiosko.example"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "*"));
    }

    @Test
    void preflightDeCorsResponde200() throws Exception {
        mockMvc.perform(options("/api/users")
                        .header(HttpHeaders.ORIGIN, "https://kiosko.example")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "content-type"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "*"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS, containsString("POST")));
    }
}
