package com.aulataller.attendance.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

import java.io.IOException;

/**
 * Las respuestas JSON de la API son pequeñas: se terminan de escribir en memoria y se envían
 * con {@code Content-Length}. Sin él, Tomcat no conoce el tamaño y comprime todo, también
 * respuestas de 50 bytes; con él respeta {@code server.compression.min-response-size}.
 * Solo aplica a {@code /api/**}.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class ContentLengthFilter extends OncePerRequestFilter {

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !RequestPaths.pathOf(request).startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        ContentCachingResponseWrapper buffered = new ContentCachingResponseWrapper(response);
        try {
            filterChain.doFilter(request, buffered);
        } finally {
            buffered.copyBodyToResponse();
        }
    }
}
