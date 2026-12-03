package com.proyecto.servicios.config;

import com.proyecto.servicios.entity.clientes.PersonaFisica;
import com.proyecto.servicios.entity.clientes.Usuario;
import com.proyecto.servicios.repositorys.clientes.UsuarioRepository;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.crypto.SecretKey;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.Optional;

/**
 * Filtro de autenticación JWT.
 * Valida la firma, expiración y estado activo del usuario/cliente en cada petición.
 */
@Component
@Slf4j
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final String jwtSecret;
    private final UsuarioRepository usuarioRepository;
    private final com.proyecto.servicios.service.SesionService sesionService;

    @Autowired
    public JwtAuthenticationFilter(@Value("${jwt.secret:}") String jwtSecret,
                                  @Autowired(required = false) UsuarioRepository usuarioRepository,
                                  @Autowired(required = false) com.proyecto.servicios.service.SesionService sesionService) {
        this.jwtSecret = jwtSecret;
        this.usuarioRepository = usuarioRepository;
        this.sesionService = sesionService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        String authHeader = request.getHeader("Authorization");

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }

        String token = authHeader.substring(7);

        try {
            Claims claims = parsearToken(token);
            String correo = claims.getSubject();

            if (correo != null && SecurityContextHolder.getContext().getAuthentication() == null) {
                if (usuarioOClienteEstaBloqueado(correo)) {
                    log.warn("Acceso JWT denegado para usuario/cliente inactivo o bloqueado: {}", correo);
                    SecurityContextHolder.clearContext();
                    escribirRespuestaError(response, HttpServletResponse.SC_FORBIDDEN, "FORBIDDEN",
                            "Usuario o cliente inactivo o bloqueado");
                    return;
                }

                // Control estricto de sesión única y cierre remoto respaldado en base de datos
                if (sesionService != null && !sesionService.esSesionActivaValida(token)) {
                    log.warn("Petición rechazada para {}: Sesión cerrada, reemplazada en otro dispositivo o expirada", correo);
                    SecurityContextHolder.clearContext();
                    escribirRespuestaError(response, HttpServletResponse.SC_UNAUTHORIZED, "SESION_INVALIDA",
                            "La sesión no es válida, ha expirado o fue abierta en otro dispositivo");
                    return;
                }

                establecerAutenticacion(correo, request);

                if (sesionService != null) {
                    sesionService.registrarActividad(token);
                }
            }

            filterChain.doFilter(request, response);

        } catch (Exception e) {
            log.error("Error validando token JWT: {}", e.getMessage());
            SecurityContextHolder.clearContext();
            escribirRespuestaError(response, HttpServletResponse.SC_UNAUTHORIZED, "UNAUTHORIZED",
                    "Token inválido o expirado");
        }
    }

    private static final String DEFAULT_JWT_SECRET = "clave_secreta_jwt_de_al_menos_256_bits_segura_gestopago_2026";

    private Claims parsearToken(String token) {
        String secret = (jwtSecret != null && !jwtSecret.isBlank() && jwtSecret.getBytes(StandardCharsets.UTF_8).length >= 32)
                ? jwtSecret
                : DEFAULT_JWT_SECRET;
        SecretKey key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        return Jwts.parserBuilder()
                .setSigningKey(key)
                .build()
                .parseClaimsJws(token)
                .getBody();
    }

    private boolean usuarioOClienteEstaBloqueado(String correo) {
        if (usuarioRepository == null) {
            return false;
        }
        Optional<Usuario> usuarioOpt = usuarioRepository.findByCorreoWithCliente(correo);
        if (usuarioOpt.isEmpty()) {
            return false;
        }
        Usuario u = usuarioOpt.get();
        PersonaFisica c = u.getCliente();
        return !u.isActivo() || (c != null && (!c.isActivo() || c.isLoginBloqueado()));
    }

    private void establecerAutenticacion(String correo, HttpServletRequest request) {
        UsernamePasswordAuthenticationToken authToken = new UsernamePasswordAuthenticationToken(
                correo, null, Collections.emptyList());
        authToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
        SecurityContextHolder.getContext().setAuthentication(authToken);
    }

    private void escribirRespuestaError(HttpServletResponse response, int status, String codigo, String mensaje)
            throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        String timestamp = LocalDateTime.now(Clock.systemDefaultZone()).toString();
        response.getWriter().write("{\"code\":\"" + codigo + "\",\"message\":\"" + mensaje + "\","
                + "\"timestamp\":\"" + timestamp + "\",\"data\":null}");
    }
}
