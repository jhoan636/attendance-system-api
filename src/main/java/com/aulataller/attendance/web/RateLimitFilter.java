package com.aulataller.attendance.web;

import com.aulataller.attendance.config.RateLimitProperties;
import com.aulataller.attendance.exception.TooManyRequestsException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

import java.io.IOException;
import java.time.Duration;

/**
 * Límite de peticiones por IP y grupo de ruta. Catálogos, salud y el resto de rutas no se limitan.
 * La respuesta 429 la escribe el {@code GlobalExceptionHandler} para que tenga el formato
 * {@code ApiError}. Corre después del filtro de CORS, así el navegador puede leer el 429.
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class RateLimitFilter extends OncePerRequestFilter {

    private static final Duration WINDOW = Duration.ofMinutes(1);
    private static final String MESSAGE = "Demasiadas peticiones. Intente de nuevo en unos segundos.";

    private final RateLimitProperties properties;
    private final RateLimiter rateLimiter;
    private final ClientIpResolver clientIpResolver;
    private final HandlerExceptionResolver exceptionResolver;

    public RateLimitFilter(RateLimitProperties properties,
                           RateLimiter rateLimiter,
                           ClientIpResolver clientIpResolver,
                           @Qualifier("handlerExceptionResolver") HandlerExceptionResolver exceptionResolver) {
        this.properties = properties;
        this.rateLimiter = rateLimiter;
        this.clientIpResolver = clientIpResolver;
        this.exceptionResolver = exceptionResolver;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !properties.enabled();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String group = groupOf(request);
        int limit = group == null ? 0 : limitOf(group);
        if (limit > 0) {
            String ip = clientIpResolver.resolve(request);
            RateLimiter.Result result = rateLimiter.acquire(group + '|' + ip, limit, WINDOW);
            if (!result.allowed()) {
                if (result.firstRejection()) {
                    // Un solo aviso por IP, grupo y ventana: bajo abuso no se llena el log.
                    log.warn("Límite de peticiones superado: grupo={} ip={} (no se repite el aviso en {} s)",
                            group, ip, result.retryAfterSeconds());
                }
                exceptionResolver.resolveException(request, response, null,
                        new TooManyRequestsException(MESSAGE, result.retryAfterSeconds()));
                return;
            }
        }
        filterChain.doFilter(request, response);
    }

    private int limitOf(String group) {
        return switch (group) {
            case "consulta-usuario" -> properties.userLookupPerMinute();
            case "alta-usuario" -> properties.userRegistrationPerMinute();
            case "asistencia" -> properties.attendancePerMinute();
            default -> 0;
        };
    }

    private static String groupOf(HttpServletRequest request) {
        String path = RequestPaths.pathOf(request);
        String method = request.getMethod();
        // HEAD lo atiende el mismo controlador que GET y revela lo mismo (200 o 404).
        if (("GET".equals(method) || "HEAD".equals(method)) && path.startsWith("/api/users/find/")) {
            return "consulta-usuario";
        }
        if ("POST".equals(method) && path.equals("/api/users")) {
            return "alta-usuario";
        }
        if ("POST".equals(method) && path.equals("/api/attendance")) {
            return "asistencia";
        }
        return null;
    }
}
