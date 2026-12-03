package com.proyecto.servicios.service;

import com.proyecto.servicios.model.otp.GenerarOtpRequest;
import com.proyecto.servicios.model.otp.GenerarOtpResponse;
import com.proyecto.servicios.model.otp.ValidarOtpRequest;
import com.proyecto.servicios.model.otp.ValidarOtpResponse;

/**
 * Servicio de generación, almacenamiento seguro mediante HMAC-SHA-256,
 * control de intentos, expiración y consumo irreversible de códigos OTP.
 */
public interface OtpService {

    /**
     * Genera un nuevo desafío OTP criptográficamente seguro para el usuario autenticado.
     */
    GenerarOtpResponse generarDesafioOtp(GenerarOtpRequest request);

    /**
     * Valida y consume de forma irreversible un código OTP para una operación específica.
     */
    ValidarOtpResponse validarDesafioOtp(ValidarOtpRequest request);

    /**
     * Comprueba si una operación financiera posee una autorización de OTP válida y no reutilizada.
     */
    boolean verificarAutorizacionOperacion(String operacionId, String authorizationToken);
}

