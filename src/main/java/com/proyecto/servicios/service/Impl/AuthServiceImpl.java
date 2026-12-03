package com.proyecto.servicios.service.Impl;

import com.proyecto.servicios.entity.clientes.PersonaFisica;
import com.proyecto.servicios.entity.clientes.Usuario;
import com.proyecto.servicios.exception.UsuarioException;
import com.proyecto.servicios.model.auth.LoginRequest;
import com.proyecto.servicios.model.auth.LoginResponse;
import com.proyecto.servicios.model.auth.VerificarCorreoRequest;
import com.proyecto.servicios.model.auth.VerificarCorreoResponse;
import com.proyecto.servicios.model.auth.VerificarCurpRequest;
import com.proyecto.servicios.model.auth.VerificarCurpResponse;
import com.proyecto.servicios.model.auth.VerificarRfcRequest;
import com.proyecto.servicios.model.auth.VerificarRfcResponse;
import com.proyecto.servicios.repositorys.clientes.PersonaFisicaRepository;
import com.proyecto.servicios.repositorys.clientes.UsuarioRepository;
import com.proyecto.servicios.service.AuthService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Service
@Slf4j
@SuppressWarnings("java:S2143") // Requerido por la firma de io.jsonwebtoken (JJWT 0.11.x) que exige java.util.Date en setIssuedAt y setExpiration
public class AuthServiceImpl implements AuthService {

    private static final String CODIGO_USUARIO = "USUARIO_ERROR";
    private static final String CODIGO_CREDENCIALES = "CREDENCIALES_INVALIDAS";
    private static final String CODIGO_CLIENTE_INACTIVO = "CLIENTE_INACTIVO";
    private static final String CODIGO_LOGIN_BLOQUEADO = "LOGIN_BLOQUEADO";

    private final UsuarioRepository usuarioRepository;
    private final PersonaFisicaRepository personaFisicaRepository;
    private final PasswordEncoder passwordEncoder;
    private final String jwtSecret;
    private final long jwtExpiration;
    private final com.proyecto.servicios.service.SesionService sesionService;

    public AuthServiceImpl(UsuarioRepository usuarioRepository,
                           PasswordEncoder passwordEncoder,
                           String jwtSecret,
                           long jwtExpiration,
                           com.proyecto.servicios.service.SesionService sesionService) {
        this(usuarioRepository, null, passwordEncoder, jwtSecret, jwtExpiration, sesionService);
    }

    @Autowired
    public AuthServiceImpl(UsuarioRepository usuarioRepository,
                           @Autowired(required = false) PersonaFisicaRepository personaFisicaRepository,
                           PasswordEncoder passwordEncoder,
                           @Value("${jwt.secret:}") String jwtSecret,
                           @Value("${jwt.expiration:86400000}") long jwtExpiration,
                           @Autowired(required = false) com.proyecto.servicios.service.SesionService sesionService) {
        this.usuarioRepository = usuarioRepository;
        this.personaFisicaRepository = personaFisicaRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtSecret = jwtSecret;
        this.jwtExpiration = jwtExpiration;
        this.sesionService = sesionService;
    }

    @Override
    @Transactional(readOnly = true)
    public VerificarCorreoResponse verificarCorreo(VerificarCorreoRequest request) {
        String correoLimpio = request.getCorreo().trim().toLowerCase();
        boolean existeEnUsuario = usuarioRepository.existsByCorreo(correoLimpio);
        boolean existeEnPersona = personaFisicaRepository != null && personaFisicaRepository.existsByCorreo(correoLimpio);
        boolean existe = existeEnUsuario || existeEnPersona;
        return VerificarCorreoResponse.builder()
                .correo(correoLimpio)
                .existe(existe)
                .disponible(!existe)
                .mensaje(existe ? "El correo ya se encuentra registrado en otra cuenta" : "Correo disponible")
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public VerificarCurpResponse verificarCurp(VerificarCurpRequest request) {
        String curpLimpia = request.getCurp().trim().toUpperCase();
        boolean existe = personaFisicaRepository != null && personaFisicaRepository.existsByCurp(curpLimpia);
        return VerificarCurpResponse.builder()
                .curp(curpLimpia)
                .existe(existe)
                .disponible(!existe)
                .mensaje(existe ? "La CURP ya se encuentra registrada en otra cuenta" : "CURP disponible")
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public VerificarRfcResponse verificarRfc(VerificarRfcRequest request) {
        String rfcLimpio = request.getRfc().trim().toUpperCase();
        boolean existe = personaFisicaRepository != null && personaFisicaRepository.existsByRfc(rfcLimpio);
        return VerificarRfcResponse.builder()
                .rfc(rfcLimpio)
                .existe(existe)
                .disponible(!existe)
                .mensaje(existe ? "El RFC ya se encuentra registrado en otra cuenta" : "RFC disponible")
                .build();
    }

    @Override
    @Transactional
    public LoginResponse login(LoginRequest request) {
        log.info("Intento de login para correo: {}", request.getCorreo());

        Usuario usuario = usuarioRepository.findByCorreo(request.getCorreo())
                .orElseThrow(() -> new UsuarioException(CODIGO_CREDENCIALES, "Credenciales inválidas", HttpStatus.UNAUTHORIZED));

        if (!usuario.isActivo()) {
            throw new UsuarioException(CODIGO_USUARIO, "Usuario inactivo", HttpStatus.FORBIDDEN);
        }

        PersonaFisica cliente = usuario.getCliente();
        if (cliente == null) {
            throw new UsuarioException(CODIGO_USUARIO, "El usuario no tiene un cliente asociado válido", HttpStatus.FORBIDDEN);
        }

        if (!cliente.isActivo()) {
            throw new UsuarioException(CODIGO_CLIENTE_INACTIVO, "El cliente titular se encuentra inactivo", HttpStatus.FORBIDDEN);
        }

        if (cliente.isLoginBloqueado()) {
            throw new UsuarioException(CODIGO_LOGIN_BLOQUEADO, "El acceso del cliente se encuentra bloqueado", HttpStatus.FORBIDDEN);
        }

        if (!passwordEncoder.matches(request.getPassword(), usuario.getPassword())) {
            throw new UsuarioException(CODIGO_CREDENCIALES, "Credenciales inválidas", HttpStatus.UNAUTHORIZED);
        }

        String token = generarToken(usuario);
        if (sesionService != null) {
            sesionService.registrarNuevaSesion(usuario, token, "WEB", null, null);
        }

        LoginResponse response = new LoginResponse();
        response.setToken(token);
        response.setClienteId(cliente.getId());
        response.setUsuarioId(usuario.getId());
        response.setCorreo(usuario.getCorreo());
        response.setNombre(cliente.getNombre() + " " + cliente.getApellidoPaterno());

        log.info("Login exitoso para clienteId={}, usuarioId={}", cliente.getId(), usuario.getId());
        return response;
    }

    private static final String DEFAULT_JWT_SECRET = "clave_secreta_jwt_de_al_menos_256_bits_segura_gestopago_2026";

    private String generarToken(Usuario usuario) {
        String secret = (jwtSecret != null && !jwtSecret.isBlank() && jwtSecret.getBytes(StandardCharsets.UTF_8).length >= 32)
                ? jwtSecret
                : DEFAULT_JWT_SECRET;
        SecretKey key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));

        Instant ahora = Instant.now();
        Instant expiracion = ahora.plus(jwtExpiration, ChronoUnit.MILLIS);

        return Jwts.builder()
                .setSubject(usuario.getCorreo())
                .claim("clienteId", usuario.getCliente().getId())
                .claim("usuarioId", usuario.getId())
                .setIssuedAt(java.util.Date.from(ahora))
                .setExpiration(java.util.Date.from(expiracion))
                .signWith(key, SignatureAlgorithm.HS256)
                .compact();
    }
}
