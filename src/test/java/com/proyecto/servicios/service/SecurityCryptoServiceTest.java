package com.proyecto.servicios.service;

import com.proyecto.servicios.service.Impl.SecurityCryptoServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SecurityCryptoServiceTest {

    private SecurityCryptoServiceImpl cryptoService;

    @BeforeEach
    void setUp() {
        cryptoService = new SecurityCryptoServiceImpl(
                "clave_secreta_otp_test_32_bytes_de_longitud_minima",
                "clave_secreta_aes_test_32_bytes_de_longitud_minima"
        );
    }

    @Test
    @DisplayName("Genera código OTP de 6 dígitos numéricos")
    void debeGenerarCodigoOtpSeisDigitos() {
        String codigo = cryptoService.generarCodigoOtp();

        assertThat(codigo)
                .isNotNull()
                .hasSize(6)
                .matches("^\\d{6}$");
    }

    @Test
    @DisplayName("Calcula hash HMAC-SHA-256 en formato hexadecimal de 64 caracteres")
    void debeCalcularHmacSha256Correctamente() {
        String codigo = "123456";
        String hash = cryptoService.calcularHmacOtp(codigo);

        assertThat(hash)
                .isNotNull()
                .hasSize(64)
                .matches("^[0-9a-f]{64}$");
    }

    @Test
    @DisplayName("Valida exitosamente código coincidente mediante HMAC-SHA-256")
    void debeValidarHmacOtpExitoso() {
        String codigo = "654321";
        String hash = cryptoService.calcularHmacOtp(codigo);

        boolean esValido = cryptoService.validarHmacOtp(codigo, hash);
        assertThat(esValido).isTrue();
    }

    @Test
    @DisplayName("Rechaza código incorrecto mediante HMAC-SHA-256")
    void debeRechazarHmacOtpIncorrecto() {
        String codigoCorrecto = "112233";
        String codigoErroneo = "998877";
        String hash = cryptoService.calcularHmacOtp(codigoCorrecto);

        boolean esValido = cryptoService.validarHmacOtp(codigoErroneo, hash);
        assertThat(esValido).isFalse();
    }

    @Test
    @DisplayName("Cifra y descifra correctamente texto sensible mediante AES-256-GCM")
    void debeCifrarYDescifrarAesGcm() {
        String textoOriginal = "desafio-123:operacion-456:usuario-789";

        String cifradoBase64 = cryptoService.cifrarAesGcm(textoOriginal);
        assertThat(cifradoBase64).isNotNull().isNotEqualTo(textoOriginal);

        String descifrado = cryptoService.descifrarAesGcm(cifradoBase64);
        assertThat(descifrado).isEqualTo(textoOriginal);
    }

    @Test
    @DisplayName("Rechaza contenido cifrado alterado o corrupto en AES-256-GCM (AEAD tag check)")
    void debeRechazarCifradoGcmAlterado() {
        String textoOriginal = "datos_sensibles_bancarios";
        String cifradoBase64 = cryptoService.cifrarAesGcm(textoOriginal);

        byte[] rawBytes = java.util.Base64.getDecoder().decode(cifradoBase64);
        rawBytes[rawBytes.length - 1] ^= 0x55;
        String cifradoManipulado = java.util.Base64.getEncoder().encodeToString(rawBytes);

        assertThatThrownBy(() -> cryptoService.descifrarAesGcm(cifradoManipulado))
                .isInstanceOf(IllegalStateException.class);
    }
}
