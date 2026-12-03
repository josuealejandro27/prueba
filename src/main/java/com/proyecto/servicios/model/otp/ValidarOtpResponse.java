package com.proyecto.servicios.model.otp;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Respuesta devuelta tras la validación de un código OTP.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ValidarOtpResponse {

    @Schema(description = "Identificador del desafío validado", example = "b89e7a2b-6c41-4c6e-8271-9c86a345de82")
    private String desafioId;

    @Schema(description = "Indica si el código fue verificado con éxito", example = "true")
    private boolean valido;

    @Schema(description = "Propósito para el cual fue consumido el código", example = "PAGO_SERVICIO")
    private String proposito;

    @Schema(description = "Operación asociada autorizada", example = "OP-20261117-001")
    private String operacionId;

    @Schema(description = "Token de autorización temporal de un solo uso emitido por el backend para liquidar la compra",
            example = "auth-token-d7e8f9a0-b1c2-3d4e-5f6a-7b8c9d0e1f2a")
    private String authorizationToken;

    @Schema(description = "Mensaje informativo del resultado", example = "Código OTP validado y consumido exitosamente")
    private String mensaje;
}

