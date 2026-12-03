package com.proyecto.servicios.controller;

import com.proyecto.servicios.enums.ApiResponseEnum;
import com.proyecto.servicios.model.ApiResponse;
import com.proyecto.servicios.model.historial.ConsultarHistorialRequest;
import com.proyecto.servicios.model.historial.DetalleHistorialRequest;
import com.proyecto.servicios.model.historial.HistorialPaginadoResponse;
import com.proyecto.servicios.model.historial.TransaccionHistorialDTO;
import com.proyecto.servicios.service.HistorialTransaccionesService;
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
 * Controlador REST para consultar el historial de compras y transacciones del usuario.
 * Garantiza auditoría local en PostgreSQL y protección Anti-IDOR.
 */
@Tag(name = "Historial de Compras", description = "Endpoints para consultar compras históricas locales y detalle de transacciones con Anti-IDOR")
@RestController
@RequestMapping("/historial")
@SecurityRequirement(name = "BearerAuth")
public class HistorialTransaccionesController {

    private final HistorialTransaccionesService historialService;

    public HistorialTransaccionesController(HistorialTransaccionesService historialService) {
        this.historialService = historialService;
    }

    @Operation(summary = "Consultar historial de compras paginado",
            description = "Devuelve el historial de compras y pagos del usuario autenticado con filtros opcionales (fechas, servicio, estado) y paginación")
    @PostMapping(value = "/consultar", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<HistorialPaginadoResponse>> consultarHistorial(
            @Valid @RequestBody ConsultarHistorialRequest request) {
        HistorialPaginadoResponse response = historialService.consultarHistorial(request);
        return ResponseEntity.ok(ApiResponse.of(ApiResponseEnum.OK, response));
    }

    @Operation(summary = "Consultar detalle de una compra por folio",
            description = "Obtiene el detalle completo de una transacción específica verificando estrictamente la titularidad del usuario")
    @PostMapping(value = "/detalle", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<TransaccionHistorialDTO>> consultarDetalle(
            @Valid @RequestBody DetalleHistorialRequest request) {
        TransaccionHistorialDTO response = historialService.consultarDetalle(request);
        return ResponseEntity.ok(ApiResponse.of(ApiResponseEnum.OK, response));
    }
}

