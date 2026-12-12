package com.aulataller.attendance.web;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

import java.util.Arrays;
import java.util.List;

/**
 * Configuración única de CORS ({@code app.cors.allowed-origins}, variable
 * {@code APP_CORS_ALLOWED_ORIGINS}). Admite varios orígenes separados por coma y comodines
 * (por ejemplo {@code https://*.vercel.app}). Por defecto {@code *}, como antes.
 * <p>
 * Es un filtro, y el primero de la cadena, para que las respuestas que no llegan a los
 * controladores (429 del límite de peticiones, 413) también lleven las cabeceras CORS y el
 * navegador pueda leerlas.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ApiCorsFilter extends CorsFilter {

    public ApiCorsFilter(@Value("${app.cors.allowed-origins:*}") String allowedOrigins) {
        super(source(allowedOrigins));
    }

    static CorsConfigurationSource source(String allowedOrigins) {
        List<String> origins = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(origin -> !origin.isEmpty())
                .toList();

        CorsConfiguration configuration = new CorsConfiguration();
        if (origins.isEmpty() || origins.contains("*")) {
            configuration.addAllowedOrigin(CorsConfiguration.ALL);
        } else {
            configuration.setAllowedOriginPatterns(origins);
        }
        configuration.setAllowedMethods(List.of("GET", "POST", "HEAD", "OPTIONS"));
        configuration.addAllowedHeader(CorsConfiguration.ALL);
        configuration.addExposedHeader("Retry-After");
        configuration.setMaxAge(1800L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}
