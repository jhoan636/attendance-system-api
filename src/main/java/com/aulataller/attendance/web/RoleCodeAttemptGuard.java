package com.aulataller.attendance.web;

import com.aulataller.attendance.config.RateLimitProperties;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Lleva la cuenta de los intentos fallidos con códigos de acceso de rol por IP
 * ({@code app.rate-limit.role-code-failures} cada {@code role-code-window-minutes}).
 */
@Component
@RequiredArgsConstructor
public class RoleCodeAttemptGuard {

    private final RateLimitProperties properties;
    private final RateLimiter rateLimiter;
    private final ClientIpResolver clientIpResolver;
    /** Proxy de Spring a la petición en curso. */
    private final HttpServletRequest request;

    /** Segundos que le quedan de bloqueo a la IP de la petición actual; 0 si no está bloqueada. */
    public long blockedSeconds() {
        if (!active()) {
            return 0;
        }
        return rateLimiter.blockedFor(key(), properties.roleCodeFailures());
    }

    public void registerFailure() {
        if (active()) {
            rateLimiter.record(key(), Duration.ofMinutes(Math.max(1, properties.roleCodeWindowMinutes())));
        }
    }

    private boolean active() {
        return properties.enabled() && properties.roleCodeFailures() > 0;
    }

    private String key() {
        return "codigo-rol|" + clientIpResolver.resolve(request);
    }
}
