package com.aulataller.attendance.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Límite de peticiones por IP ({@code app.rate-limit.*}). Los valores por defecto son holgados:
 * todos los usuarios del kiosko salen por la misma IP. Un límite en 0 desactiva ese grupo.
 * {@code clientIpHeader} vacío = detección automática (ver {@code ClientIpResolver}).
 */
@ConfigurationProperties(prefix = "app.rate-limit")
public record RateLimitProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("120") int userLookupPerMinute,
        @DefaultValue("120") int attendancePerMinute,
        @DefaultValue("30") int userRegistrationPerMinute,
        @DefaultValue("10") int roleCodeFailures,
        @DefaultValue("15") int roleCodeWindowMinutes,
        @DefaultValue("") String clientIpHeader,
        @DefaultValue("10000") int maxEntries
) {
}
