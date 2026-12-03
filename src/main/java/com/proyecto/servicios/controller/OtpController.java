package com.proyecto.servicios.controller;

import com.proyecto.servicios.enums.ApiResponseEnum;
import com.proyecto.servicios.model.ApiResponse;
import com.proyecto.servicios.model.otp.GenerarOtpRequest;
import com.proyecto.servicios.model.otp.GenerarOtpResponse;
import com.proyecto.servicios.model.otp.ValidarOtpRequest;
import com.proyecto.servicios.model.otp.ValidarOtpResponse;
import com.proyecto.servicios.service.OtpService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoints para generación, almacenamiento y validación de códigos de un solo uso (OTP).
 */
@Tag(name = "Autenticación de Segundo Factor & OTP", description = "Endpoints para generación y validación de códigos OTP")
@RestController
@RequestMapping("/otp")
@SecurityRequirement(name = "BearerAuth")
public class OtpController {

    private final OtpService otpService;

    public OtpController(OtpService otpService) {
        this.otpService = otpService;
    }

    @Operation(
            summary = "Generar desafío OTP de un solo uso",
            description = "Genera un código numérico criptográficamente seguro de 6 dígitos asociado al usuario y operación. "
                    + "Almacena su hash HMAC-SHA-256 en la base de datos con expiración y límite de intentos."
    )
    @PostMapping(value = "/generar", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<GenerarOtpResponse>> generarOtp(@Valid @RequestBody GenerarOtpRequest request) {
        GenerarOtpResponse response = otpService.generarDesafioOtp(request);
        return ResponseEntity.ok(ApiResponse.of(ApiResponseEnum.OK, response));
    }

    @Operation(
            summary = "Validar y consumir código OTP",
            description = "Compara el código proporcionado mediante HMAC-SHA-256 en tiempo constante, verifica vigencia y límites de intentos. "
                    + "Si es correcto, consume el código de forma irreversible e invalida reutilizaciones futuras."
    )
    @PostMapping(value = "/validar", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<ValidarOtpResponse>> validarOtp(@Valid @RequestBody ValidarOtpRequest request) {
        ValidarOtpResponse response = otpService.validarDesafioOtp(request);
        return ResponseEntity.ok(ApiResponse.of(ApiResponseEnum.OK, response));
    }
}

