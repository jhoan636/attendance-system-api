package com.aulataller.attendance.web;

import com.aulataller.attendance.config.RateLimitProperties;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Enumeration;

/**
 * IP del cliente para el límite de peticiones. Detrás del proxy de Railway la conexión llega
 * desde el proxy, así que la IP real viene en una cabecera. Solo se confía en lo que escribe el
 * proxy, nunca en lo que puede enviar el cliente:
 * <ol>
 *   <li>{@code X-Real-IP}, que el proxy fija con la IP del cliente;</li>
 *   <li>si no viene, el <b>último</b> valor de {@code X-Forwarded-For} (el que añade el proxy
 *   más cercano; los anteriores los puede inventar el cliente);</li>
 *   <li>si no hay cabeceras, la dirección de la conexión.</li>
 * </ol>
 * Con {@code app.rate-limit.client-ip-header} se puede fijar una cabecera concreta (se usa su
 * último valor) si la plataforma entrega la IP en otra.
 */
@Component
public class ClientIpResolver {

    static final String REAL_IP = "X-Real-IP";
    static final String FORWARDED_FOR = "X-Forwarded-For";

    private static final int MAX_LENGTH = 64;

    private final String configuredHeader;

    public ClientIpResolver(RateLimitProperties properties) {
        String header = properties.clientIpHeader();
        this.configuredHeader = StringUtils.hasText(header) ? header.trim() : null;
    }

    public String resolve(HttpServletRequest request) {
        String ip;
        if (configuredHeader != null) {
            ip = lastValue(request, configuredHeader);
        } else {
            ip = lastValue(request, REAL_IP);
            if (ip == null) {
                ip = lastValue(request, FORWARDED_FOR);
            }
        }
        if (ip == null) {
            ip = request.getRemoteAddr();
        }
        if (ip == null) {
            return "desconocida";
        }
        return ip.length() > MAX_LENGTH ? ip.substring(0, MAX_LENGTH) : ip;
    }

    /** Último valor no vacío de la cabecera (última línea y, dentro de ella, tras la última coma). */
    private static String lastValue(HttpServletRequest request, String header) {
        Enumeration<String> lines = request.getHeaders(header);
        String last = null;
        while (lines != null && lines.hasMoreElements()) {
            String line = lines.nextElement();
            if (line == null) {
                continue;
            }
            for (String part : line.split(",")) {
                if (StringUtils.hasText(part)) {
                    last = part.trim();
                }
            }
        }
        return last;
    }
}
