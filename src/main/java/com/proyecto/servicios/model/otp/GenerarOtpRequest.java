package com.proyecto.servicios.model.otp;

import com.proyecto.servicios.enums.PropositoOtp;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * Petición para solicitar un nuevo desafío de autenticación OTP.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GenerarOtpRequest {

    @Schema(description = "Propósito o contexto de la validación", example = "PAGO_SERVICIO", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "El propósito del OTP es obligatorio")
    private PropositoOtp proposito;

    @Schema(description = "Identificador único de la operación pendiente a autorizar (ej. folio o clave de compra)", example = "OP-20261117-001")
    private String operacionId;

    @Schema(description = "Monto de la operación vinculada (para evitar manipulación de montos posteriores)", example = "150.00")
    private BigDecimal monto;
}

