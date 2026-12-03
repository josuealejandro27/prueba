package com.proyecto.servicios.model.transacciones;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Solicitud para reenviar o despachar el comprobante de pago digital
 * al correo del cliente mediante Brevo.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EnviarReciboCorreoRequest {

    @NotBlank(message = "El folio de la transacción es obligatorio")
    @Schema(description = "Folio único de la transacción (UUID)", example = "d2199133-5b22-4695-8d36-fcba42f044be")
    private String folio;

    @Schema(description = "Correo alternativo opcional; si se omite, se envía al correo registrado del titular de la cuenta", example = "cliente@correo.com")
    private String correo;
}
