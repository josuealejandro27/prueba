package com.proyecto.servicios.service.Impl;

import com.proyecto.servicios.entity.clientes.Usuario;
import com.proyecto.servicios.entity.seguridad.DesafioOtp;
import com.proyecto.servicios.enums.EstadoOtp;
import com.proyecto.servicios.exception.UsuarioException;
import com.proyecto.servicios.model.otp.GenerarOtpRequest;
import com.proyecto.servicios.model.otp.GenerarOtpResponse;
import com.proyecto.servicios.model.otp.ValidarOtpRequest;
import com.proyecto.servicios.model.otp.ValidarOtpResponse;
import com.proyecto.servicios.repositorys.clientes.UsuarioRepository;
import com.proyecto.servicios.repositorys.seguridad.DesafioOtpRepository;
import com.proyecto.servicios.service.BrevoEmailService;
import com.proyecto.servicios.service.OtpService;
import com.proyecto.servicios.service.SecurityCryptoService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Implementación del servicio de doble autenticación (2FA / One-Time Password):
 * - Generación segura con SecureRandom y envío por correo exclusivamente mediante Brevo.
 * - Soporte simultáneo de validación por código recibido en correo (Outlook, Gmail, etc.)
 *   y código TOTP generado por la aplicación Google Authenticator (RFC 6238).
 * - Almacenamiento seguro mediante HMAC-SHA-256 (sin texto plano).
 * - Comparación en tiempo constante, expiración, límite de intentos y consumo irreversible.
 */
@Service
@Slf4j
public class OtpServiceImpl implements OtpService {

    private final DesafioOtpRepository desafioOtpRepository;
    private final UsuarioRepository usuarioRepository;
    private final SecurityCryptoService securityCryptoService;
    private final BrevoEmailService brevoEmailService;
    private final int expiracionSegundos;
    private final int maxIntentosPermitidos;

    public OtpServiceImpl(
            DesafioOtpRepository desafioOtpRepository,
            UsuarioRepository usuarioRepository,
            SecurityCryptoService securityCryptoService,
            @Value("${app.security.otp.expiracion-segundos:300}") int expiracionSegundos,
            @Value("${app.security.otp.max-intentos:3}") int maxIntentosPermitidos) {
        this(desafioOtpRepository, usuarioRepository, securityCryptoService, null, expiracionSegundos, maxIntentosPermitidos);
    }

    @Autowired
    public OtpServiceImpl(
            DesafioOtpRepository desafioOtpRepository,
            UsuarioRepository usuarioRepository,
            SecurityCryptoService securityCryptoService,
            @Autowired(required = false) BrevoEmailService brevoEmailService,
            @Value("${app.security.otp.expiracion-segundos:300}") int expiracionSegundos,
            @Value("${app.security.otp.max-intentos:3}") int maxIntentosPermitidos) {
        this.desafioOtpRepository = desafioOtpRepository;
        this.usuarioRepository = usuarioRepository;
        this.securityCryptoService = securityCryptoService;
        this.brevoEmailService = brevoEmailService;
        this.expiracionSegundos = expiracionSegundos;
        this.maxIntentosPermitidos = maxIntentosPermitidos;
    }

    @Override
    @Transactional
    public GenerarOtpResponse generarDesafioOtp(GenerarOtpRequest request) {
        Usuario usuario = obtenerUsuarioAutenticado();

        log.info("Generando desafío OTP 2FA para usuario ID: {} con propósito: {}", usuario.getId(), request.getProposito());

        // 1. Invalidar desafíos previos pendientes para la misma operación o propósito
        if (request.getOperacionId() != null && !request.getOperacionId().isBlank()) {
            List<DesafioOtp> anteriores = desafioOtpRepository.findByUsuarioIdAndOperacionIdAndEstado(
                    usuario.getId(), request.getOperacionId().trim(), EstadoOtp.PENDIENTE);
            for (DesafioOtp d : anteriores) {
                d.setEstado(EstadoOtp.EXPIRADO);
                desafioOtpRepository.save(d);
            }
        } else {
            List<DesafioOtp> anteriores = desafioOtpRepository.findByUsuarioIdAndPropositoAndEstado(
                    usuario.getId(), request.getProposito(), EstadoOtp.PENDIENTE);
            for (DesafioOtp d : anteriores) {
                d.setEstado(EstadoOtp.EXPIRADO);
                desafioOtpRepository.save(d);
            }
        }

        // 2. Generar código seguro de 6 dígitos numéricos
        String codigoPlano = securityCryptoService.generarCodigoOtp();

        // 3. Calcular hash seguro HMAC-SHA-256 para persistencia
        String codigoHash = securityCryptoService.calcularHmacOtp(codigoPlano);

        LocalDateTime ahora = LocalDateTime.now(Clock.systemDefaultZone());
        LocalDateTime expiracion = ahora.plusSeconds(expiracionSegundos);
        String desafioId = UUID.randomUUID().toString();

        DesafioOtp nuevoDesafio = DesafioOtp.builder()
                .desafioId(desafioId)
                .usuario(usuario)
                .codigoHash(codigoHash)
                .proposito(request.getProposito())
                .operacionId(request.getOperacionId() != null ? request.getOperacionId().trim() : null)
                .monto(request.getMonto())
                .intentosFallidos(0)
                .maxIntentos(maxIntentosPermitidos)
                .estado(EstadoOtp.PENDIENTE)
                .fechaCreacion(ahora)
                .fechaExpiracion(expiracion)
                .build();

        desafioOtpRepository.save(nuevoDesafio);

        // 4. Derivar llave TOTP y URI para Google Authenticator del usuario
        String totpSecret = securityCryptoService.generarSecretoTotpBase32(usuario.getCorreo());
        String otpAuthUri = securityCryptoService.construirOtpAuthUri(usuario.getCorreo(), totpSecret);

        // 5. Enviar notificación 2FA al correo del usuario exclusivamente a través de Brevo
        boolean enviadoCorreo = false;
        if (brevoEmailService != null) {
            String nombreUsuario = (usuario.getCliente() != null && usuario.getCliente().getNombre() != null)
                    ? (usuario.getCliente().getNombre() + " " + usuario.getCliente().getApellidoPaterno())
                    : usuario.getCorreo();
            enviadoCorreo = brevoEmailService.enviarCodigo2Fa(
                    usuario.getCorreo(),
                    nombreUsuario,
                    codigoPlano,
                    request.getProposito().name(),
                    totpSecret,
                    otpAuthUri
            );
        }

        log.info("Desafío OTP 2FA generado exitosamente con ID: {}, expira en {} segundos (enviadoBrevo={})",
                desafioId, expiracionSegundos, enviadoCorreo);

        return GenerarOtpResponse.builder()
                .desafioId(desafioId)
                .proposito(request.getProposito().name())
                .operacionId(nuevoDesafio.getOperacionId())
                .expiraEnSegundos(expiracionSegundos)
                .maxIntentos(maxIntentosPermitidos)
                .codigoSimulado(codigoPlano)
                .correoDestino(usuario.getCorreo())
                .proveedorCorreo("BREVO")
                .enviadoPorCorreo(enviadoCorreo)
                .totpSecret(totpSecret)
                .otpAuthUri(otpAuthUri)
                .mensaje("Desafío 2FA generado exitosamente (compatible con código enviado por Brevo al correo y Google Authenticator). Vigencia de 5 minutos.")
                .build();
    }

    @Override
    @Transactional
    public ValidarOtpResponse validarDesafioOtp(ValidarOtpRequest request) {
        Usuario usuario = obtenerUsuarioAutenticado();

        log.info("Validando desafío OTP ID: {} para usuario ID: {}", request.getDesafioId(), usuario.getId());

        DesafioOtp desafio = desafioOtpRepository.findByDesafioId(request.getDesafioId().trim())
                .orElseThrow(() -> new UsuarioException("OTP_NO_ENCONTRADO", "El desafío OTP solicitado no existe", HttpStatus.NOT_FOUND));

        // Validación de pertenencia (Anti-IDOR)
        if (!desafio.getUsuario().getId().equals(usuario.getId())) {
            log.warn("Intento de validación cruzada no autorizada: usuario {} intentó validar desafío de usuario {}",
                    usuario.getId(), desafio.getUsuario().getId());
            throw new UsuarioException("OTP_NO_AUTORIZADO", "El desafío OTP no pertenece al usuario autenticado", HttpStatus.FORBIDDEN);
        }

        // Validación de operación cruzada
        if (request.getOperacionId() != null && !request.getOperacionId().isBlank()
                && desafio.getOperacionId() != null && !desafio.getOperacionId().equals(request.getOperacionId().trim())) {
            throw new UsuarioException("OTP_OPERACION_INCORRECTA", "El desafío OTP no corresponde a la operación indicada", HttpStatus.BAD_REQUEST);
        }

        // Validación de estados
        if (desafio.getEstado() == EstadoOtp.CONSUMIDO) {
            log.warn("Intento de reutilización de OTP ya consumido: desafioId {}", desafio.getDesafioId());
            throw new UsuarioException("OTP_YA_CONSUMIDO", "El código OTP ya fue utilizado previamente y no puede reutilizarse", HttpStatus.CONFLICT);
        }

        if (desafio.getEstado() == EstadoOtp.BLOQUEADO) {
            log.warn("Intento de validación en desafío bloqueado: desafioId {}", desafio.getDesafioId());
            throw new UsuarioException("OTP_BLOQUEADO", "El desafío se encuentra bloqueado por haber excedido el número máximo de intentos permitidos", HttpStatus.LOCKED);
        }

        LocalDateTime ahora = LocalDateTime.now(Clock.systemDefaultZone());
        if (desafio.getEstado() == EstadoOtp.EXPIRADO || ahora.isAfter(desafio.getFechaExpiracion())) {
            desafio.setEstado(EstadoOtp.EXPIRADO);
            desafioOtpRepository.save(desafio);
            log.warn("Intento de validación en desafío expirado: desafioId {}", desafio.getDesafioId());
            throw new UsuarioException("OTP_EXPIRADO", "El código OTP ha expirado", HttpStatus.GONE);
        }

        // Validación dual: código OTP enviado por correo (HMAC-SHA-256) O código TOTP de Google Authenticator (RFC 6238)
        boolean codigoCorreoValido = securityCryptoService.validarHmacOtp(request.getCodigo(), desafio.getCodigoHash());
        boolean codigoGoogleAuthenticatorValido = false;
        if (!codigoCorreoValido && usuario.getCorreo() != null) {
            String totpSecret = securityCryptoService.generarSecretoTotpBase32(usuario.getCorreo());
            codigoGoogleAuthenticatorValido = securityCryptoService.validarCodigoTotp(totpSecret, request.getCodigo());
        }

        boolean codigoValido = codigoCorreoValido || codigoGoogleAuthenticatorValido;

        if (!codigoValido) {
            int nuevosIntentos = desafio.getIntentosFallidos() + 1;
            desafio.setIntentosFallidos(nuevosIntentos);

            if (nuevosIntentos >= desafio.getMaxIntentos()) {
                desafio.setEstado(EstadoOtp.BLOQUEADO);
                desafioOtpRepository.save(desafio);
                log.warn("Desafío OTP bloqueado por alcanzar el límite de {} intentos fallidos: desafioId {}",
                        desafio.getMaxIntentos(), desafio.getDesafioId());
                throw new UsuarioException("OTP_BLOQUEADO", "Código incorrecto. Se alcanzó el límite máximo de intentos y el desafío ha sido bloqueado por seguridad", HttpStatus.LOCKED);
            }

            desafioOtpRepository.save(desafio);
            int restantes = desafio.getMaxIntentos() - nuevosIntentos;
            log.warn("Código OTP incorrecto para desafioId {}. Intentos restantes: {}", desafio.getDesafioId(), restantes);
            throw new UsuarioException("OTP_INCORRECTO", "El código OTP ingresado es incorrecto. Intentos restantes: " + restantes, HttpStatus.UNAUTHORIZED);
        }

        // Consumo irreversible del desafío (un solo uso)
        desafio.setEstado(EstadoOtp.CONSUMIDO);
        desafio.setFechaConsumo(ahora);
        desafioOtpRepository.save(desafio);

        // Generación de Authorization Token sellado con AES-256-GCM
        String tokenPayload = desafio.getDesafioId() + ":" + (desafio.getOperacionId() != null ? desafio.getOperacionId() : "") + ":" + usuario.getId();
        String authorizationToken = securityCryptoService.cifrarAesGcm(tokenPayload);

        log.info("Desafío OTP ID: {} validado y consumido exitosamente", desafio.getDesafioId());

        return ValidarOtpResponse.builder()
                .desafioId(desafio.getDesafioId())
                .valido(true)
                .proposito(desafio.getProposito().name())
                .operacionId(desafio.getOperacionId())
                .authorizationToken(authorizationToken)
                .mensaje("Código de autenticación validado y consumido exitosamente")
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean verificarAutorizacionOperacion(String operacionId, String authorizationToken) {
        if (operacionId == null || operacionId.isBlank() || authorizationToken == null || authorizationToken.isBlank()) {
            return false;
        }

        try {
            String payloadDescifrado = securityCryptoService.descifrarAesGcm(authorizationToken.trim());
            String[] partes = payloadDescifrado.split(":", 3);
            if (partes.length < 3) {
                return false;
            }

            String desafioId = partes[0];
            String operacionEnToken = partes[1];
            Long usuarioIdEnToken = Long.parseLong(partes[2]);

            Usuario usuario = obtenerUsuarioAutenticado();
            if (!usuario.getId().equals(usuarioIdEnToken)) {
                return false;
            }

            if (!operacionId.trim().equals(operacionEnToken)) {
                return false;
            }

            return desafioOtpRepository.findByDesafioId(desafioId)
                    .map(d -> d.getEstado() == EstadoOtp.CONSUMIDO && usuario.getId().equals(d.getUsuario().getId()))
                    .orElse(false);

        } catch (Exception e) {
            log.warn("Error al verificar token de autorización de operación: {}", e.getMessage());
            return false;
        }
    }

    private Usuario obtenerUsuarioAutenticado() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            throw new UsuarioException("NO_AUTENTICADO", "La operación requiere una sesión autenticada activa", HttpStatus.UNAUTHORIZED);
        }

        String correo = auth.getName();
        return usuarioRepository.findByCorreo(correo)
                .orElseThrow(() -> new UsuarioException("USUARIO_NO_ENCONTRADO", "Usuario autenticado no localizado en el sistema: " + correo, HttpStatus.UNAUTHORIZED));
    }
}
