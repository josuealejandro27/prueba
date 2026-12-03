package com.proyecto.servicios.service.Impl;

import com.proyecto.servicios.entity.clientes.Usuario;
import com.proyecto.servicios.entity.seguridad.SesionActiva;
import com.proyecto.servicios.enums.EstadoSesion;
import com.proyecto.servicios.exception.UsuarioException;
import com.proyecto.servicios.model.sesion.CerrarSesionRequest;
import com.proyecto.servicios.model.sesion.SesionResponse;
import com.proyecto.servicios.repositorys.clientes.UsuarioRepository;
import com.proyecto.servicios.repositorys.seguridad.SesionActivaRepository;
import com.proyecto.servicios.service.SesionService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

/**
 * Implementación centralizada de administración de sesiones únicas multi-plataforma.
 * Asegura la exclusividad de sesión en PostgreSQL para Web y Flutter.
 */
@Service
@Slf4j
public class SesionServiceImpl implements SesionService {

    private static final String CODIGO_SESION_NO_ENCONTRADA = "SESION_NO_ENCONTRADA";

    private final SesionActivaRepository sesionActivaRepository;
    private final UsuarioRepository usuarioRepository;
    private final long jwtExpirationMs;
    private final long maxInactividadSegundos;

    public SesionServiceImpl(
            SesionActivaRepository sesionActivaRepository,
            UsuarioRepository usuarioRepository,
            @Value("${jwt.expiration:86400000}") long jwtExpirationMs,
            @Value("${app.security.session.inactividad-segundos:1800}") long maxInactividadSegundos) {
        this.sesionActivaRepository = sesionActivaRepository;
        this.usuarioRepository = usuarioRepository;
        this.jwtExpirationMs = jwtExpirationMs;
        this.maxInactividadSegundos = maxInactividadSegundos;
    }

    @Override
    @Transactional
    public SesionActiva registrarNuevaSesion(Usuario usuario, String rawToken, String plataforma, String deviceInfo, String ipOrigen) {
        log.info("Registrando sesión única para usuario ID: {} desde plataforma: {}", usuario.getId(), plataforma);

        LocalDateTime ahora = LocalDateTime.now(Clock.systemDefaultZone());

        // 1. Detección y cierre de sesión activa previa (Regla de Exclusividad de Sesión Única)
        List<SesionActiva> activasPrevias = sesionActivaRepository.findAllByUsuarioIdAndEstado(usuario.getId(), EstadoSesion.ACTIVA);
        for (SesionActiva activaPrevia : activasPrevias) {
            log.warn("Cerrando remotamente sesión activa previa ID {} (plataforma: {}) para usuario ID {}",
                    activaPrevia.getSessionId(), activaPrevia.getPlataforma(), usuario.getId());
            activaPrevia.setEstado(EstadoSesion.CERRADA_REMOTA);
            activaPrevia.setFechaCierre(ahora);
            sesionActivaRepository.save(activaPrevia);
        }
        if (!activasPrevias.isEmpty()) {
            sesionActivaRepository.flush();
        }

        // 2. Creación de la nueva sesión activa respaldada en PostgreSQL
        String tokenHash = calcularHashToken(rawToken);
        LocalDateTime expiracion = ahora.plusSeconds(jwtExpirationMs / 1000);

        SesionActiva nuevaSesion = SesionActiva.builder()
                .sessionId(UUID.randomUUID().toString())
                .sessionTokenHash(tokenHash)
                .usuario(usuario)
                .plataforma(plataforma != null && !plataforma.isBlank() ? plataforma.trim() : "WEB")
                .deviceInfo(deviceInfo != null ? deviceInfo.trim() : null)
                .ipOrigen(ipOrigen != null ? ipOrigen.trim() : null)
                .estado(EstadoSesion.ACTIVA)
                .fechaCreacion(ahora)
                .fechaExpiracion(expiracion)
                .ultimaActividad(ahora)
                .build();

        return sesionActivaRepository.save(nuevaSesion);
    }

    @Override
    @Transactional(readOnly = true)
    public SesionResponse obtenerSesionActiva() {
        Usuario usuario = obtenerUsuarioAutenticado();

        SesionActiva sesion = sesionActivaRepository.findByUsuarioIdAndEstado(usuario.getId(), EstadoSesion.ACTIVA)
                .orElseThrow(() -> new UsuarioException(CODIGO_SESION_NO_ENCONTRADA, "No existe una sesión activa para este usuario", HttpStatus.NOT_FOUND));

        return mapToResponse(sesion);
    }

    @Override
    @Transactional
    public SesionResponse cerrarSesionActual() {
        Usuario usuario = obtenerUsuarioAutenticado();
        log.info("Cierre voluntario de sesión para usuario ID: {}", usuario.getId());

        SesionActiva sesion = sesionActivaRepository.findByUsuarioIdAndEstado(usuario.getId(), EstadoSesion.ACTIVA)
                .orElseThrow(() -> new UsuarioException(CODIGO_SESION_NO_ENCONTRADA, "No hay una sesión activa para cerrar", HttpStatus.NOT_FOUND));

        sesion.setEstado(EstadoSesion.CERRADA_MANUAL);
        sesion.setFechaCierre(LocalDateTime.now(Clock.systemDefaultZone()));
        sesion = sesionActivaRepository.save(sesion);

        return mapToResponse(sesion);
    }

    @Override
    @Transactional
    public SesionResponse cerrarSesionRemota(CerrarSesionRequest request) {
        Usuario usuario = obtenerUsuarioAutenticado();
        log.info("Cierre remoto solicitado por usuario ID: {}", usuario.getId());

        SesionActiva sesion;
        if (request != null && request.getSessionId() != null && !request.getSessionId().isBlank()) {
            sesion = sesionActivaRepository.findBySessionId(request.getSessionId().trim())
                    .orElseThrow(() -> new UsuarioException(CODIGO_SESION_NO_ENCONTRADA, "Sesión remota no encontrada", HttpStatus.NOT_FOUND));

            if (!sesion.getUsuario().getId().equals(usuario.getId())) {
                throw new UsuarioException("SESION_NO_AUTORIZADA", "No tiene permiso para cerrar una sesión ajena", HttpStatus.FORBIDDEN);
            }
        } else {
            sesion = sesionActivaRepository.findByUsuarioIdAndEstado(usuario.getId(), EstadoSesion.ACTIVA)
                    .orElseThrow(() -> new UsuarioException(CODIGO_SESION_NO_ENCONTRADA, "No existe sesión activa para cerrar remotamente", HttpStatus.NOT_FOUND));
        }

        sesion.setEstado(EstadoSesion.CERRADA_REMOTA);
        sesion.setFechaCierre(LocalDateTime.now(Clock.systemDefaultZone()));
        sesion = sesionActivaRepository.save(sesion);

        return mapToResponse(sesion);
    }

    @Override
    @Transactional
    public boolean esSesionActivaValida(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return false;
        }

        String hash = calcularHashToken(rawToken);
        SesionActiva sesion = sesionActivaRepository.findBySessionTokenHash(hash).orElse(null);

        if (sesion == null || sesion.getEstado() != EstadoSesion.ACTIVA) {
            return false;
        }

        LocalDateTime ahora = LocalDateTime.now(Clock.systemDefaultZone());

        // Control de expiración total
        if (ahora.isAfter(sesion.getFechaExpiracion())) {
            sesion.setEstado(EstadoSesion.EXPIRADA);
            sesion.setFechaCierre(ahora);
            sesionActivaRepository.save(sesion);
            log.info("Sesión ID {} expirada por tiempo máximo", sesion.getSessionId());
            return false;
        }

        // Control de inactividad
        if (ahora.isAfter(sesion.getUltimaActividad().plusSeconds(maxInactividadSegundos))) {
            sesion.setEstado(EstadoSesion.EXPIRADA);
            sesion.setFechaCierre(ahora);
            sesionActivaRepository.save(sesion);
            log.info("Sesión ID {} expirada por inactividad ({} segundos)", sesion.getSessionId(), maxInactividadSegundos);
            return false;
        }

        return true;
    }

    @Override
    @Transactional
    public void registrarActividad(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return;
        }
        String hash = calcularHashToken(rawToken);
        sesionActivaRepository.findBySessionTokenHash(hash).ifPresent(sesion -> {
            if (sesion.getEstado() == EstadoSesion.ACTIVA) {
                sesion.setUltimaActividad(LocalDateTime.now(Clock.systemDefaultZone()));
                sesionActivaRepository.save(sesion);
            }
        });
    }

    private String calcularHashToken(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = digest.digest(rawToken.trim().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashBytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Algoritmo SHA-256 no disponible para hash de sesión", e);
        }
    }

    private Usuario obtenerUsuarioAutenticado() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            throw new UsuarioException("NO_AUTENTICADO", "Operación no autorizada: requiere sesión activa", HttpStatus.UNAUTHORIZED);
        }

        String correo = auth.getName();
        return usuarioRepository.findByCorreo(correo)
                .orElseThrow(() -> new UsuarioException("USUARIO_NO_ENCONTRADO", "Usuario no encontrado: " + correo, HttpStatus.UNAUTHORIZED));
    }

    private SesionResponse mapToResponse(SesionActiva sesion) {
        return SesionResponse.builder()
                .sessionId(sesion.getSessionId())
                .usuarioId(sesion.getUsuario().getId())
                .correo(sesion.getUsuario().getCorreo())
                .plataforma(sesion.getPlataforma())
                .deviceInfo(sesion.getDeviceInfo())
                .ipOrigen(sesion.getIpOrigen())
                .estado(sesion.getEstado())
                .fechaCreacion(sesion.getFechaCreacion())
                .fechaExpiracion(sesion.getFechaExpiracion())
                .ultimaActividad(sesion.getUltimaActividad())
                .fechaCierre(sesion.getFechaCierre())
                .build();
    }
}

