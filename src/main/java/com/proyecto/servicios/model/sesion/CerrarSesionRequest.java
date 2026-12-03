package com.proyecto.servicios.model.sesion;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Petición para cerrar la sesión voluntariamente o de forma remota.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CerrarSesionRequest {

    @Schema(description = "Identificador opcional de la sesión a cerrar (si no se proporciona se cierra la sesión activa actual)",
            example = "a1b2c3d4-e5f6-7890-abcd-ef1234567890")
    private String sessionId;

    @Schema(description = "Motivo de cierre", example = "Cierre manual por el usuario")
    private String motivo;
}

