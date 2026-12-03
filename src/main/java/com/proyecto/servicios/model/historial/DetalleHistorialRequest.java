package com.proyecto.servicios.model.historial;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Petición para consultar el detalle de una compra específica mediante su folio único.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DetalleHistorialRequest {

    @Schema(description = "Folio único de la transacción", example = "a1b2c3d4-e5f6-7890-abcd-ef1234567890")
    @NotBlank(message = "El folio de la transacción es obligatorio")
    @Size(max = 36, message = "El folio no puede superar los 36 caracteres")
    private String folio;
}

