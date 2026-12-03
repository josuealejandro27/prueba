package com.proyecto.servicios.service;

/**
 * Servicio criptográfico central para seguridad interna:
 * - Generación de OTP criptográficamente segura.
 * - Hash y validación segura de OTP mediante HMAC-SHA-256 en tiempo constante.
 * - Soporte de segundo factor TOTP (RFC 6238) compatible con Google Authenticator.
 * - Cifrado y descifrado autenticado mediante AES-256-GCM para datos sensibles.
 */
public interface SecurityCryptoService {

    /**
     * Genera un código OTP numérico de seis dígitos de alta entropía.
     */
    String generarCodigoOtp();

    /**
     * Calcula el hash HMAC-SHA-256 del código o texto plano en hexadecimal.
     */
    String calcularHmacOtp(String codigoPlano);

    /**
     * Valida si un código en claro coincide con el hash almacenado utilizando comparación en tiempo constante.
     */
    boolean validarHmacOtp(String codigoPlano, String hashEsperado);

    /**
     * Cifra datos sensibles recuperables utilizando AES-256-GCM.
     */
    String cifrarAesGcm(String textoPlano);

    /**
     * Descifra datos previamente cifrados con AES-256-GCM.
     */
    String descifrarAesGcm(String textoCifradoBase64);

    /**
     * Deriva una llave secreta Base32 determinista (RFC 4648) por usuario para Google Authenticator (TOTP).
     */
    default String generarSecretoTotpBase32(String identificadorUsuario) {
        return "";
    }

    /**
     * Construye la URI estándar otpauth://totp/... para vincular con Google Authenticator.
     */
    default String construirOtpAuthUri(String correoUsuario, String secretoBase32) {
        return "";
    }

    /**
     * Genera el código TOTP (RFC 6238) de 6 dígitos para la ventana de tiempo actual (30 segundos).
     */
    default String generarCodigoTotpActual(String secretoBase32) {
        return "";
    }

    /**
     * Valida si un código de 6 dígitos corresponde al TOTP de Google Authenticator en la ventana actual (±1 ventana).
     */
    default boolean validarCodigoTotp(String secretoBase32, String codigoIngresado) {
        return false;
    }
}
