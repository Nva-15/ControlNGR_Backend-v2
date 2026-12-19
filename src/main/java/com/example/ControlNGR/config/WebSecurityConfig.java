package com.example.ControlNGR.config;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;

import com.example.ControlNGR.security.Roles;

@Configuration
@EnableWebSecurity
public class WebSecurityConfig {

    @Autowired
    private JWTFilter jwtFilter;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .csrf(csrf -> csrf.disable())
            .authorizeHttpRequests(auth -> auth
                // IMPORTANTE: Permitir /error para ver excepciones reales (400, 500) en vez de 403
                .requestMatchers("/error").permitAll()
                
                // Recursos estáticos y rutas de Angular
                .requestMatchers(
                    "/",
                    "/index.html",
                    "/login",
                    "/dashboard",
                    "/empleados",
                    "/asistencias",
                    "/asistencia",
                    "/solicitudes",
                    "/horarios",
                    "/organigrama",
                    "/reportes",
                    "/eventos",
                    "/eventos/**",
                    "/admin",
                    "/admin/**",
                    "/cambiar-password",
                    "/img/**",
                    "/css/**",
                    "/js/**",
                    "/static/**",
                    "/resources/**",
                    "/uploads/**",
                    "/assets/**",
                    "/media/**",
                    "/favicon.ico",
                    "/*.png",
                    "/*.jpg",
                    "/*.jpeg",
                    "/*.gif",
                    "/*.svg",
                    "/*.ico",
                    "/*.html",
                    "/*.js",           // Archivos JavaScript de Angular
                    "/*.css",          // Archivos CSS de Angular
                    "/*.map",          // Source maps
                    "/*.woff",         // Fuentes
                    "/*.woff2",        // Fuentes
                    "/*.ttf",          // Fuentes
                    "/*.eot",          // Fuentes
                    "/chunk-*.js",     // Chunks de Angular
                    "/main-*.js",      // Main bundle de Angular
                    "/polyfills-*.js", // Polyfills de Angular
                    "/scripts-*.js",   // Scripts de Angular
                    "/styles-*.css",   // Estilos de Angular
                    "/webjars/**"
                ).permitAll()
                
                // Endpoints públicos de API (login). El resto de /api/auth valida el usuario en el controlador
                .requestMatchers("/api/auth/**").permitAll()
                // Estado del mantenimiento (restauración de un respaldo): lo consulta cualquiera
                .requestMatchers(HttpMethod.GET, "/api/mantenimiento").permitAll()

                // PANEL MAESTRO - solo admin
                .requestMatchers("/api/admin/**").hasRole("ADMIN")

                // EMPLEADOS - ver: todos; crear/editar/eliminar: jefaturas, supervisores, gestor y admin
                // (el controlador valida sobre que empleados puede actuar cada rol)
                .requestMatchers(HttpMethod.GET, "/api/empleados/exportar").hasAnyAuthority(Roles.ACCESO_SUPERVISION, Roles.ROLE_ADMIN)
                .requestMatchers(HttpMethod.GET, "/api/empleados/**").hasAnyAuthority(Roles.ACCESO_PERSONAL, Roles.ROLE_ADMIN)
                .requestMatchers(HttpMethod.PUT, "/api/empleados/actualizar-perfil/**", "/api/empleados/actualizar-email/**")
                    .hasAnyAuthority(Roles.ACCESO_PERSONAL, Roles.ROLE_ADMIN)
                .requestMatchers("/api/empleados/**").hasAnyAuthority(Roles.ACCESO_SUPERVISION, Roles.ROLE_ADMIN)

                // HORARIOS - ver: todos; modificar: jefaturas, supervisores, gestor y admin
                .requestMatchers(HttpMethod.GET, "/api/horarios/**", "/api/horarios-semanales/**")
                    .hasAnyAuthority(Roles.ACCESO_PERSONAL, Roles.ROLE_ADMIN)
                .requestMatchers("/api/horarios/**", "/api/horarios-semanales/**").hasAnyAuthority(Roles.ACCESO_SUPERVISION, Roles.ROLE_ADMIN)

                // Imagenes de perfil
                .requestMatchers("/api/imagenes/**").hasAnyAuthority(Roles.ACCESO_PERSONAL, Roles.ROLE_ADMIN)

                // Récord de asistencia propio (el servicio valida que el panel lo haya habilitado);
                // dashboard y fichas: jefaturas (el servicio limita supervisores y gestores a su equipo)
                .requestMatchers(HttpMethod.GET, "/api/reportes-asistencia/mi-record").hasAuthority(Roles.ACCESO_PERSONAL)
                .requestMatchers("/api/reportes-asistencia/**").hasAuthority(Roles.ACCESO_SUPERVISION)

                // Listados y reportes de todo el personal: solo quienes tienen personal a cargo
                .requestMatchers(HttpMethod.GET, "/api/asistencia", "/api/asistencia/fecha/**", "/api/asistencia/rango",
                        "/api/asistencia/hoy", "/api/asistencia/reporte/rango",
                        "/api/solicitudes/todas", "/api/solicitudes/pendientes", "/api/solicitudes/historial",
                        "/api/solicitudes/exportar/**")
                    .hasAuthority(Roles.ACCESO_SUPERVISION)
                .requestMatchers(HttpMethod.POST, "/api/asistencia/verificar-salidas").hasAuthority(Roles.ACCESO_SUPERVISION)

                // Reconocimiento facial: el controlador valida sobre que empleado puede actuar cada rol
                .requestMatchers("/api/face/**").hasAnyAuthority(Roles.ACCESO_PERSONAL, Roles.ROLE_ADMIN)

                // Asistencia, solicitudes, saldos y notificaciones: solo personal (el admin no marca ni solicita)
                .requestMatchers("/api/asistencia/**", "/api/solicitudes/**", "/api/saldos/**", "/api/notificaciones/**")
                    .hasAuthority(Roles.ACCESO_PERSONAL)

                // EVENTOS - ver, responder y comentar: todo el personal; crear/editar/eliminar y ver los
                // resultados (respuestas de cada persona y estadísticas): gestion
                .requestMatchers(HttpMethod.GET, "/api/eventos/*/estadisticas", "/api/eventos/*/respuestas")
                    .hasAuthority(Roles.ACCESO_SUPERVISION)
                .requestMatchers(HttpMethod.GET, "/api/eventos/**").hasAuthority(Roles.ACCESO_PERSONAL)
                .requestMatchers(HttpMethod.POST, "/api/eventos/responder", "/api/eventos/*/comentarios")
                    .hasAuthority(Roles.ACCESO_PERSONAL)
                .requestMatchers("/api/eventos/**").hasAuthority(Roles.ACCESO_SUPERVISION)

                // + HERRAMIENTAS - ver: todo el personal y admin; crear/editar/eliminar: gestion y admin
                .requestMatchers(HttpMethod.GET, "/api/herramientas/**").hasAnyAuthority(Roles.ACCESO_PERSONAL, Roles.ROLE_ADMIN)
                .requestMatchers("/api/herramientas/**").hasAnyAuthority(Roles.ACCESO_SUPERVISION, Roles.ROLE_ADMIN)

                // El resto requiere autenticación
                .anyRequest().authenticated()
            )
            .exceptionHandling(ex -> ex
                // Respuestas JSON claras en lugar de redirigir a la pagina de error
                .authenticationEntryPoint((request, response, e) ->
                    escribirError(response, 401, "No autenticado. Inicie sesión nuevamente."))
                .accessDeniedHandler((request, response, e) ->
                    escribirError(response, 403, "No tiene permisos para realizar esta acción")))
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));

        http.addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    private static void escribirError(jakarta.servlet.http.HttpServletResponse response, int status, String mensaje)
            throws java.io.IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"error\":\"" + mensaje + "\",\"success\":false}");
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();

        // Permitir acceso desde localhost (desarrollo) y desde cualquier IP en red local (producción)
        // En Docker la web y la API comparten origen (nginx). Esto cubre el desarrollo (ng serve)
        // y el acceso directo por IP de la red local, con http o https.
        configuration.setAllowedOriginPatterns(Arrays.asList(
            "http://localhost:*", "https://localhost:*",
            "http://127.0.0.1:*", "https://127.0.0.1:*",
            "http://192.168.*.*:*", "https://192.168.*.*:*",
            "http://10.*.*.*:*", "https://10.*.*.*:*",
            "http://172.16.*.*:*", "https://172.16.*.*:*"
        ));

        configuration.setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH", "HEAD"));
        configuration.setAllowedHeaders(Arrays.asList("*")); // Permitir todos los headers
        configuration.setExposedHeaders(Arrays.asList("Authorization"));
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }
}