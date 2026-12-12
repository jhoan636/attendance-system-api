package com.aulataller.attendance.controller;

import com.aulataller.attendance.dto.user.UserResponse;
import com.aulataller.attendance.service.AttendanceService;
import com.aulataller.attendance.service.CatalogService;
import com.aulataller.attendance.service.UserService;
import com.aulataller.attendance.web.ClientIpResolver;
import com.aulataller.attendance.web.RateLimiter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest
@Import({RateLimiter.class, ClientIpResolver.class})
@TestPropertySource(properties = {
        "app.rate-limit.enabled=false",
        "app.rate-limit.user-lookup-per-minute=1"
})
class RateLimitDisabledTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserService userService;
    @MockitoBean
    private AttendanceService attendanceService;
    @MockitoBean
    private CatalogService catalogService;

    @Test
    void conElInterruptorApagadoNoSeLimita() throws Exception {
        when(userService.getByNationalId(anyString())).thenReturn(UserResponse.builder().nationalId("1").build());

        for (int i = 0; i < 5; i++) {
            mockMvc.perform(get("/api/users/find/123456")).andExpect(status().isOk());
        }
    }
}
