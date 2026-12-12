package com.aulataller.attendance.web;

import com.aulataller.attendance.exception.PayloadTooLargeException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

import java.io.IOException;

/**
 * Rechaza con 413 los cuerpos de más de {@code app.max-body-bytes} (16 KB por defecto; las
 * peticiones reales del kiosko pesan menos de 2 KB). Un valor de 0 o negativo lo desactiva.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 30)
public class BodySizeLimitFilter extends OncePerRequestFilter {

    private final long maxBytes;
    private final HandlerExceptionResolver exceptionResolver;

    public BodySizeLimitFilter(@Value("${app.max-body-bytes:16384}") long maxBytes,
                               @Qualifier("handlerExceptionResolver") HandlerExceptionResolver exceptionResolver) {
        this.maxBytes = maxBytes;
        this.exceptionResolver = exceptionResolver;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return maxBytes <= 0;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        long declared = request.getContentLengthLong();
        if (declared > maxBytes) {
            exceptionResolver.resolveException(request, response, null, new PayloadTooLargeException());
            return;
        }
        // Sin Content-Length el tamaño solo se conoce al leer: se corta la lectura al pasar del tope.
        filterChain.doFilter(declared < 0 ? new LimitedBodyRequest(request, maxBytes) : request, response);
    }
}
