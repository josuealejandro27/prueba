package com.proyecto.servicios.controller;

import com.proyecto.servicios.enums.ApiResponseEnum;
import com.proyecto.servicios.model.ApiResponse;
import com.proyecto.servicios.model.auth.LoginRequest;
import com.proyecto.servicios.model.auth.LoginResponse;
import com.proyecto.servicios.model.sesion.SesionResponse;
import com.proyecto.servicios.service.AuthService;
import com.proyecto.servicios.service.SesionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Autenticación & Seguridad", description = "Endpoints para la autenticación y seguridad del sistema")
@RestController
public class AuthController {

    private final AuthService authService;
    private final SesionService sesionService;

    @Autowired
    public AuthController(AuthService authService, @Autowired(required = false) SesionService sesionService) {
        this.authService = authService;
        this.sesionService = sesionService;
    }

    @Operation(summary = "Iniciar sesión")
    @PostMapping(value = "/auth/login", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<LoginResponse>> login(@Valid @RequestBody LoginRequest request) {
        LoginResponse response = authService.login(request);
        return ResponseEntity.ok(ApiResponse.of(ApiResponseEnum.OK, response));
    }

    @Operation(summary = "Verificar disponibilidad de correo electrónico")
    @PostMapping(value = "/auth/verificar-correo", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<com.proyecto.servicios.model.auth.VerificarCorreoResponse>> verificarCorreo(
            @Valid @RequestBody com.proyecto.servicios.model.auth.VerificarCorreoRequest request) {
        var response = authService.verificarCorreo(request);
        return ResponseEntity.ok(ApiResponse.of(ApiResponseEnum.OK, response));
    }

    @Operation(summary = "Verificar disponibilidad de CURP")
    @PostMapping(value = "/auth/verificar-curp", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<com.proyecto.servicios.model.auth.VerificarCurpResponse>> verificarCurp(
            @Valid @RequestBody com.proyecto.servicios.model.auth.VerificarCurpRequest request) {
        var response = authService.verificarCurp(request);
        return ResponseEntity.ok(ApiResponse.of(ApiResponseEnum.OK, response));
    }

    @Operation(summary = "Verificar disponibilidad de RFC")
    @PostMapping(value = "/auth/verificar-rfc", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<com.proyecto.servicios.model.auth.VerificarRfcResponse>> verificarRfc(
            @Valid @RequestBody com.proyecto.servicios.model.auth.VerificarRfcRequest request) {
        var response = authService.verificarRfc(request);
        return ResponseEntity.ok(ApiResponse.of(ApiResponseEnum.OK, response));
    }

    @Operation(summary = "Cerrar sesión activa")
    @PostMapping(value = "/auth/logout", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<SesionResponse>> logout() {
        SesionResponse response = null;
        if (sesionService != null) {
            response = sesionService.cerrarSesionActual();
        }
        SecurityContextHolder.clearContext();
        return ResponseEntity.ok(ApiResponse.of(ApiResponseEnum.OK, response));
    }
}
