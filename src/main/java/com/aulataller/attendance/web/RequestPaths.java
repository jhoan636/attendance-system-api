package com.aulataller.attendance.web;

import jakarta.servlet.http.HttpServletRequest;

/** Utilidad para los filtros que deciden según la ruta. */
final class RequestPaths {

    private RequestPaths() {
    }

    /** Ruta ya decodificada y normalizada por el contenedor (igual que la que resuelve Spring MVC). */
    static String pathOf(HttpServletRequest request) {
        String servletPath = request.getServletPath();
        String pathInfo = request.getPathInfo();
        return (servletPath != null ? servletPath : "") + (pathInfo != null ? pathInfo : "");
    }
}
