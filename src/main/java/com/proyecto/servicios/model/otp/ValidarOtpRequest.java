package com.proyecto.servicios.model.otp;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

/**
 * Petición para validar y consumir un código de un solo uso (OTP).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ValidarOtpRequest {

    @Schema(description = "Identificador único del desafío OTP recibido en la generación",
            requiredMode = Schema.RequiredMode.REQUIRED,
            example = "b89e7a2b-6c41-4c6e-8271-9c86a345de82")
    @NotBlank(message = "El identificador del desafío es obligatorio")
    private String desafioId;

    @Schema(description = "Código de 6 dígitos numéricos",
            requiredMode = Schema.RequiredMode.REQUIRED,
            example = "492810")
    @NotBlank(message = "El código de autenticación es obligatorio")
    @Pattern(regexp = "^\\d{6}$", message = "El código OTP debe contener exactamente 6 dígitos numéricos")
    @ToString.Exclude // Excluir de logs para prevenir fuga de información sensible
    private String codigo;

    @Schema(description = "Identificador de la operación que se valida (opcional para validación cruzada)",
            example = "OP-20261117-001")
    private String operacionId;
}

