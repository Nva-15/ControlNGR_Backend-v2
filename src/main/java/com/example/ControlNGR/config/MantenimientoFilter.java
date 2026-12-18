package com.example.ControlNGR.config;

import com.example.ControlNGR.service.MantenimientoService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Durante una restauración responde 503 a toda la API antes de tocar la base de datos (ni siquiera
 * se valida el token, porque las tablas se están reemplazando). Solo queda abierto /api/mantenimiento.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class MantenimientoFilter extends OncePerRequestFilter {

    static final String RUTA_ESTADO = "/api/mantenimiento";

    private final MantenimientoService mantenimiento;

    public MantenimientoFilter(MantenimientoService mantenimiento) {
        this.mantenimiento = mantenimiento;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String ruta = request.getRequestURI().substring(request.getContextPath().length());
        return !mantenimiento.activo() || !ruta.startsWith("/api/") || ruta.equals(RUTA_ESTADO);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        // En desarrollo la web va en otro puerto: sin esto el navegador ocultaría el mensaje
        String origen = request.getHeader("Origin");
        if (origen != null) {
            response.setHeader("Access-Control-Allow-Origin", origen);
            response.setHeader("Vary", "Origin");
        }
        response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        response.setHeader("Retry-After", "30");
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"error\":\"" + MantenimientoService.MENSAJE + "\",\"mantenimiento\":true}");
    }
}
