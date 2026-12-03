package com.proyecto.servicios.config;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    @Value("${app.cors.allowed-origins:${CORS_ALLOWED_ORIGINS:http://localhost:*,http://127.0.0.1:*,https://*.onrender.com,https://*.railway.app,https://*.up.railway.app,*}}")
    private String allowedOriginsCsv;

    @Value("${app.security.h2-console-enabled:false}")
    private boolean h2ConsoleEnabled;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        List<String> origenes = Arrays.stream(allowedOriginsCsv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
        if (origenes.isEmpty()) {
            origenes = List.of("http://localhost:*", "http://127.0.0.1:*", "https://*.onrender.com", "https://*.railway.app", "https://*.up.railway.app", "*");
        }
        configuration.setAllowedOriginPatterns(origenes);
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH", "HEAD"));
        configuration.setAllowedHeaders(List.of(
                "Authorization",
                "Content-Type",
                "Accept",
                "Origin",
                "X-Requested-With",
                "X-Device-Id",
                "X-Platform",
                "X-Idempotency-Key",
                "Access-Control-Request-Method",
                "Access-Control-Request-Headers"
        ));
        configuration.setExposedHeaders(List.of(
                "Authorization",
                "X-Idempotency-Key",
                "Content-Disposition"
        ));
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    @Bean
    @SuppressWarnings("java:S4502") // CSRF deshabilitado de forma segura: API REST completamente stateless basada en Bearer JWT, sin sesiones HTTP ni cookies de autenticación
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .csrf(csrf -> csrf.disable())
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> {
                auth
                    // Permitir todas las peticiones preflight OPTIONS para clientes Web y Flutter Web
                    .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                    // Público: login y verificación de correo, CURP y RFC para alta
                    .requestMatchers(HttpMethod.POST, "/auth/login", "/auth/verificar-correo", "/auth/verificar-curp", "/auth/verificar-rfc").permitAll()
                    // Público: registro inicial de un cliente
                    .requestMatchers(HttpMethod.POST, "/clientes/agregar").permitAll()
                    // Público: consultas de catálogos demográficos/geográficos para registro
                    .requestMatchers(HttpMethod.POST, "/catalogos/*/consultar", "/catalogos/*/buscar").permitAll()
                    // Público: proxy de logotipos e imágenes de referencia de GestoPago para <img> / Flutter Web
                    .requestMatchers(HttpMethod.GET, "/gestopago/logo/**", "/gestopago/referencia/**").permitAll()
                    // Documentación OpenAPI y health check básico
                    .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**", "/v3/api-docs.yaml").permitAll()
                    .requestMatchers("/actuator/health", "/actuator/info").permitAll();

                // H2 Console habilitado únicamente cuando se activa explícitamente en entorno local de pruebas
                if (h2ConsoleEnabled) {
                    auth.requestMatchers("/h2-console/**").permitAll();
                } else {
                    auth.requestMatchers("/h2-console/**").denyAll();
                }

                // Todos los demás endpoints requieren autenticación JWT mediante Spring Security
                auth.anyRequest().authenticated();
            })
            .exceptionHandling(ex -> ex
                .authenticationEntryPoint((request, response, authException) -> {
                    response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                    response.setContentType("application/json");
                    response.setCharacterEncoding("UTF-8");
                    response.getWriter().write("{\"code\":\"UNAUTHORIZED\",\"message\":\"No autenticado o token inválido\","
                            + "\"timestamp\":\"" + LocalDateTime.now(Clock.systemDefaultZone()) + "\",\"data\":null}");
                })
                .accessDeniedHandler((request, response, accessDeniedException) -> {
                    response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                    response.setContentType("application/json");
                    response.setCharacterEncoding("UTF-8");
                    response.getWriter().write("{\"code\":\"FORBIDDEN\",\"message\":\"Acceso denegado\","
                            + "\"timestamp\":\"" + LocalDateTime.now(Clock.systemDefaultZone()) + "\",\"data\":null}");
                })
            )
            .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }
}
