package com.proyecto.servicios.service;

import com.proyecto.servicios.entity.clientes.Usuario;
import com.proyecto.servicios.entity.seguridad.DesafioOtp;
import com.proyecto.servicios.enums.EstadoOtp;
import com.proyecto.servicios.enums.PropositoOtp;
import com.proyecto.servicios.exception.UsuarioException;
import com.proyecto.servicios.model.otp.GenerarOtpRequest;
import com.proyecto.servicios.model.otp.GenerarOtpResponse;
import com.proyecto.servicios.model.otp.ValidarOtpRequest;
import com.proyecto.servicios.model.otp.ValidarOtpResponse;
import com.proyecto.servicios.repositorys.clientes.UsuarioRepository;
import com.proyecto.servicios.repositorys.seguridad.DesafioOtpRepository;
import com.proyecto.servicios.service.Impl.OtpServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OtpServiceTest {

    @Mock
    private DesafioOtpRepository desafioOtpRepository;

    @Mock
    private UsuarioRepository usuarioRepository;

    @Mock
    private SecurityCryptoService securityCryptoService;

    @Mock
    private Authentication authentication;

    @Mock
    private SecurityContext securityContext;

    private OtpServiceImpl otpService;
    private Usuario usuarioMock;

    @BeforeEach
    void setUp() {
        otpService = new OtpServiceImpl(
                desafioOtpRepository,
                usuarioRepository,
                securityCryptoService,
                300,
                3
        );

        usuarioMock = new Usuario();
        usuarioMock.setId(10L);
        usuarioMock.setCorreo("usuario.test@gmail.com");

        when(securityContext.getAuthentication()).thenReturn(authentication);
        SecurityContextHolder.setContext(securityContext);
        when(authentication.isAuthenticated()).thenReturn(true);
        org.mockito.Mockito.lenient().when(authentication.getName()).thenReturn("usuario.test@gmail.com");
        org.mockito.Mockito.lenient().when(usuarioRepository.findByCorreo("usuario.test@gmail.com")).thenReturn(Optional.of(usuarioMock));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Genera desafío OTP exitosamente y almacena el hash HMAC-SHA-256")
    void debeGenerarDesafioOtpExitosamente() {
        GenerarOtpRequest request = GenerarOtpRequest.builder()
                .proposito(PropositoOtp.PAGO_SERVICIO)
                .operacionId("OP-100")
                .monto(new BigDecimal("250.00"))
                .build();

        when(securityCryptoService.generarCodigoOtp()).thenReturn("123456");
        when(securityCryptoService.calcularHmacOtp("123456")).thenReturn("hash-hmac-64-caracteres-de-prueba-abcdef1234567890abcdef123456789012");
        when(desafioOtpRepository.findByUsuarioIdAndOperacionIdAndEstado(eq(10L), eq("OP-100"), eq(EstadoOtp.PENDIENTE)))
                .thenReturn(Collections.emptyList());

        GenerarOtpResponse response = otpService.generarDesafioOtp(request);

        assertThat(response).isNotNull();
        assertThat(response.getDesafioId()).isNotBlank();
        assertThat(response.getCodigoSimulado()).isEqualTo("123456");
        assertThat(response.getExpiraEnSegundos()).isEqualTo(300L);
        assertThat(response.getOperacionId()).isEqualTo("OP-100");

        ArgumentCaptor<DesafioOtp> captor = ArgumentCaptor.forClass(DesafioOtp.class);
        verify(desafioOtpRepository).save(captor.capture());
        DesafioOtp guardado = captor.getValue();
        assertThat(guardado.getCodigoHash()).isEqualTo("hash-hmac-64-caracteres-de-prueba-abcdef1234567890abcdef123456789012");
        assertThat(guardado.getEstado()).isEqualTo(EstadoOtp.PENDIENTE);
        assertThat(guardado.getUsuario().getId()).isEqualTo(10L);
    }

    @Test
    @DisplayName("Valida y consume exitosamente un código OTP")
    void debeValidarYConsumirOtpExitosamente() {
        DesafioOtp desafio = DesafioOtp.builder()
                .id(1L)
                .desafioId("desafio-uuid-1")
                .usuario(usuarioMock)
                .codigoHash("hash-correcto")
                .proposito(PropositoOtp.PAGO_SERVICIO)
                .operacionId("OP-100")
                .intentosFallidos(0)
                .maxIntentos(3)
                .estado(EstadoOtp.PENDIENTE)
                .fechaCreacion(LocalDateTime.now().minusMinutes(1))
                .fechaExpiracion(LocalDateTime.now().plusMinutes(4))
                .build();

        ValidarOtpRequest request = ValidarOtpRequest.builder()
                .desafioId("desafio-uuid-1")
                .codigo("123456")
                .operacionId("OP-100")
                .build();

        when(desafioOtpRepository.findByDesafioId("desafio-uuid-1")).thenReturn(Optional.of(desafio));
        when(securityCryptoService.validarHmacOtp("123456", "hash-correcto")).thenReturn(true);
        when(securityCryptoService.cifrarAesGcm(anyString())).thenReturn("mock-aes-auth-token");

        ValidarOtpResponse response = otpService.validarDesafioOtp(request);

        assertThat(response).isNotNull();
        assertThat(response.isValido()).isTrue();
        assertThat(response.getAuthorizationToken()).isEqualTo("mock-aes-auth-token");
        assertThat(desafio.getEstado()).isEqualTo(EstadoOtp.CONSUMIDO);
        assertThat(desafio.getFechaConsumo()).isNotNull();

        verify(desafioOtpRepository).save(desafio);
    }

    @Test
    @DisplayName("Rechaza reutilización de código OTP ya consumido (Anti-Replay)")
    void debeRechazarOtpYaConsumido() {
        DesafioOtp desafio = DesafioOtp.builder()
                .desafioId("desafio-uuid-consumido")
                .usuario(usuarioMock)
                .estado(EstadoOtp.CONSUMIDO)
                .fechaExpiracion(LocalDateTime.now().plusMinutes(5))
                .build();

        ValidarOtpRequest request = ValidarOtpRequest.builder()
                .desafioId("desafio-uuid-consumido")
                .codigo("123456")
                .build();

        when(desafioOtpRepository.findByDesafioId("desafio-uuid-consumido")).thenReturn(Optional.of(desafio));

        assertThatThrownBy(() -> otpService.validarDesafioOtp(request))
                .isInstanceOf(UsuarioException.class)
                .satisfies(ex -> {
                    UsuarioException ue = (UsuarioException) ex;
                    assertThat(ue.getCode()).isEqualTo("OTP_YA_CONSUMIDO");
                    assertThat(ue.getHttpStatus()).isEqualTo(HttpStatus.CONFLICT);
                });
    }

    @Test
    @DisplayName("Rechaza código OTP expirado")
    void debeRechazarOtpExpirado() {
        DesafioOtp desafio = DesafioOtp.builder()
                .desafioId("desafio-uuid-expirado")
                .usuario(usuarioMock)
                .estado(EstadoOtp.PENDIENTE)
                .fechaExpiracion(LocalDateTime.now().minusSeconds(10))
                .build();

        ValidarOtpRequest request = ValidarOtpRequest.builder()
                .desafioId("desafio-uuid-expirado")
                .codigo("123456")
                .build();

        when(desafioOtpRepository.findByDesafioId("desafio-uuid-expirado")).thenReturn(Optional.of(desafio));

        assertThatThrownBy(() -> otpService.validarDesafioOtp(request))
                .isInstanceOf(UsuarioException.class)
                .satisfies(ex -> {
                    UsuarioException ue = (UsuarioException) ex;
                    assertThat(ue.getCode()).isEqualTo("OTP_EXPIRADO");
                    assertThat(ue.getHttpStatus()).isEqualTo(HttpStatus.GONE);
                });

        assertThat(desafio.getEstado()).isEqualTo(EstadoOtp.EXPIRADO);
    }

    @Test
    @DisplayName("Bloquea el desafío tras alcanzar el límite de intentos fallidos")
    void debeBloquearDesafioAlAlcanzarLimiteIntentos() {
        DesafioOtp desafio = DesafioOtp.builder()
                .desafioId("desafio-uuid-intentos")
                .usuario(usuarioMock)
                .codigoHash("hash-correcto")
                .intentosFallidos(2) // Ya tenía 2 intentos
                .maxIntentos(3)
                .estado(EstadoOtp.PENDIENTE)
                .fechaExpiracion(LocalDateTime.now().plusMinutes(5))
                .build();

        ValidarOtpRequest request = ValidarOtpRequest.builder()
                .desafioId("desafio-uuid-intentos")
                .codigo("999999")
                .build();

        when(desafioOtpRepository.findByDesafioId("desafio-uuid-intentos")).thenReturn(Optional.of(desafio));
        when(securityCryptoService.validarHmacOtp("999999", "hash-correcto")).thenReturn(false);

        assertThatThrownBy(() -> otpService.validarDesafioOtp(request))
                .isInstanceOf(UsuarioException.class)
                .satisfies(ex -> {
                    UsuarioException ue = (UsuarioException) ex;
                    assertThat(ue.getCode()).isEqualTo("OTP_BLOQUEADO");
                    assertThat(ue.getHttpStatus()).isEqualTo(HttpStatus.LOCKED);
                });

        assertThat(desafio.getEstado()).isEqualTo(EstadoOtp.BLOQUEADO);
        assertThat(desafio.getIntentosFallidos()).isEqualTo(3);
    }

    @Test
    @DisplayName("Rechaza validación si el desafío pertenece a otro usuario (Anti-IDOR)")
    void debeRechazarDesafioDeOtroUsuario() {
        Usuario otroUsuario = new Usuario();
        otroUsuario.setId(99L);

        DesafioOtp desafio = DesafioOtp.builder()
                .desafioId("desafio-ajeno")
                .usuario(otroUsuario)
                .estado(EstadoOtp.PENDIENTE)
                .fechaExpiracion(LocalDateTime.now().plusMinutes(5))
                .build();

        ValidarOtpRequest request = ValidarOtpRequest.builder()
                .desafioId("desafio-ajeno")
                .codigo("123456")
                .build();

        when(desafioOtpRepository.findByDesafioId("desafio-ajeno")).thenReturn(Optional.of(desafio));

        assertThatThrownBy(() -> otpService.validarDesafioOtp(request))
                .isInstanceOf(UsuarioException.class)
                .satisfies(ex -> {
                    UsuarioException ue = (UsuarioException) ex;
                    assertThat(ue.getCode()).isEqualTo("OTP_NO_AUTORIZADO");
                    assertThat(ue.getHttpStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                });
    }

    @Test
    @DisplayName("Valida desafío OTP con código TOTP de Google Authenticator y verifica exclusividad de Brevo")
    void debeValidarConGoogleAuthenticatorYExclusividadBrevo() {
        com.proyecto.servicios.service.Impl.SecurityCryptoServiceImpl cryptoReal =
                new com.proyecto.servicios.service.Impl.SecurityCryptoServiceImpl(
                        "clave_secreta_otp_de_prueba_minimo_32_bytes_2026",
                        "clave_aes_gcm_interna_de_prueba_minimo_32_bytes_2026"
                );
        com.proyecto.servicios.service.Impl.BrevoEmailServiceImpl brevoService =
                new com.proyecto.servicios.service.Impl.BrevoEmailServiceImpl(
                        null, "BREVO", "smtp-relay.brevo.com", "", "", "",
                        "https://api.brevo.com/v3/smtp/email",
                        "notificaciones@banco.com", "Banco"
                );

        OtpServiceImpl otpServiceConBrevo = new OtpServiceImpl(
                desafioOtpRepository, usuarioRepository, cryptoReal, brevoService, 300, 3
        );

        usuarioMock.setCorreo("cliente.prueba@outlook.com");
        when(authentication.getName()).thenReturn("cliente.prueba@outlook.com");
        when(usuarioRepository.findByCorreo("cliente.prueba@outlook.com")).thenReturn(Optional.of(usuarioMock));

        GenerarOtpRequest genReq = GenerarOtpRequest.builder()
                .proposito(PropositoOtp.LOGIN_2FA)
                .operacionId("LOGIN-OUTLOOK-01")
                .build();

        GenerarOtpResponse genResp = otpServiceConBrevo.generarDesafioOtp(genReq);
        assertThat(genResp.getProveedorCorreo()).isEqualTo("BREVO");
        assertThat(genResp.getCorreoDestino()).isEqualTo("cliente.prueba@outlook.com");
        assertThat(genResp.getTotpSecret()).isNotBlank();
        assertThat(genResp.getOtpAuthUri()).startsWith("otpauth://totp/");

        // Generar el código actual de 6 dígitos de Google Authenticator usando el secreto TOTP del usuario
        String codigoGoogleAuthenticator = cryptoReal.generarCodigoTotpActual(genResp.getTotpSecret());

        DesafioOtp desafioGuardado = DesafioOtp.builder()
                .id(55L)
                .desafioId(genResp.getDesafioId())
                .usuario(usuarioMock)
                .codigoHash(cryptoReal.calcularHmacOtp(genResp.getCodigoSimulado()))
                .proposito(PropositoOtp.LOGIN_2FA)
                .operacionId("LOGIN-OUTLOOK-01")
                .intentosFallidos(0)
                .maxIntentos(3)
                .estado(EstadoOtp.PENDIENTE)
                .fechaCreacion(LocalDateTime.now().minusSeconds(10))
                .fechaExpiracion(LocalDateTime.now().plusMinutes(4))
                .build();

        when(desafioOtpRepository.findByDesafioId(genResp.getDesafioId())).thenReturn(Optional.of(desafioGuardado));

        ValidarOtpRequest valReq = ValidarOtpRequest.builder()
                .desafioId(genResp.getDesafioId())
                .codigo(codigoGoogleAuthenticator)
                .operacionId("LOGIN-OUTLOOK-01")
                .build();

        ValidarOtpResponse valResp = otpServiceConBrevo.validarDesafioOtp(valReq);
        assertThat(valResp.isValido()).isTrue();
        assertThat(valResp.getAuthorizationToken()).isNotBlank();

        // Verificar que BrevoEmailService rechaza cualquier otro proveedor distinto a Brevo
        com.proyecto.servicios.service.Impl.BrevoEmailServiceImpl proveedorInvalido =
                new com.proyecto.servicios.service.Impl.BrevoEmailServiceImpl(
                        null, "GMAIL", "smtp.gmail.com", "", "", "",
                        "https://api.brevo.com/v3/smtp/email",
                        "notificaciones@banco.com", "Banco"
                );
        assertThatThrownBy(proveedorInvalido::validarProveedorExclusivoBrevo)
                .isInstanceOf(UsuarioException.class)
                .extracting(ex -> ((UsuarioException) ex).getCode())
                .isEqualTo("PROVEEDOR_CORREO_NO_PERMITIDO");
    }
}

