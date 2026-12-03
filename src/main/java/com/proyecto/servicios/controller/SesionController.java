package com.proyecto.servicios.controller;

import com.proyecto.servicios.enums.ApiResponseEnum;
import com.proyecto.servicios.model.ApiResponse;
import com.proyecto.servicios.model.sesion.CerrarSesionRequest;
import com.proyecto.servicios.model.sesion.SesionResponse;
import com.proyecto.servicios.service.SesionService;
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
 * Controlador REST para la gestión de sesiones únicas activas en Web y Flutter.
 */
@Tag(name = "Sesiones Únicas", description = "Endpoints para consultar y administrar la sesión activa y cierre remoto multi-dispositivo")
@RestController
@RequestMapping("/sesiones")
@SecurityRequirement(name = "BearerAuth")
public class SesionController {

    private final SesionService sesionService;

    public SesionController(SesionService sesionService) {
        this.sesionService = sesionService;
    }

    @Operation(summary = "Consultar sesión activa actual", description = "Obtiene los detalles de la sesión única activa del usuario autenticado")
    @PostMapping(value = "/activa", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<SesionResponse>> obtenerSesionActiva() {
        SesionResponse response = sesionService.obtenerSesionActiva();
        return ResponseEntity.ok(ApiResponse.of(ApiResponseEnum.OK, response));
    }

    @Operation(summary = "Cerrar sesión actual voluntariamente", description = "Invalida la sesión activa actual del usuario en la base de datos")
    @PostMapping(value = "/cerrar", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<SesionResponse>> cerrarSesionActual() {
        SesionResponse response = sesionService.cerrarSesionActual();
        return ResponseEntity.ok(ApiResponse.of(ApiResponseEnum.OK, response));
    }

    @Operation(summary = "Cerrar sesión remota", description = "Cierra de forma controlada una sesión remota o específica por su identificador")
    @PostMapping(value = "/cerrar-remota", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<SesionResponse>> cerrarSesionRemota(@Valid @RequestBody CerrarSesionRequest request) {
        SesionResponse response = sesionService.cerrarSesionRemota(request);
        return ResponseEntity.ok(ApiResponse.of(ApiResponseEnum.OK, response));
    }
}

