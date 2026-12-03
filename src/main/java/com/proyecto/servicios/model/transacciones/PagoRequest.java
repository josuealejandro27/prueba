package com.proyecto.servicios.model.transacciones;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PagoRequest {

    @Schema(description = "Número de cuenta bancaria de 16 dígitos numéricos", example = "1234567890123456")
    @NotBlank(message = "El número de cuenta es obligatorio")
    @Size(min = 16, max = 16, message = "El número de cuenta debe tener exactamente 16 caracteres")
    @Pattern(regexp = "^\\d{16}$", message = "El número de cuenta debe contener únicamente 16 dígitos numéricos")
    private String numeroCuenta;

    @Schema(description = "Identificador del servicio en Gestopago", example = "105")
    @NotNull(message = "El identificador del servicio es obligatorio")
    @Positive(message = "El identificador del servicio debe ser un número positivo")
    private Long idServicio;

    @Schema(description = "Identificador del producto en Gestopago", example = "201")
    @NotNull(message = "El identificador del producto es obligatorio")
    @Positive(message = "El identificador del producto debe ser un número positivo")
    private Long idProducto;

    @Schema(description = "Monto de la transacción", example = "99.90")
    @NotNull(message = "El monto es obligatorio")
    @DecimalMin(value = "0.01", message = "El monto a pagar debe ser mayor a 0")
    @Digits(integer = 8, fraction = 2, message = "El monto no puede tener más de 8 enteros y 2 decimales")
    private BigDecimal monto;

    @Schema(description = "Identificador del distribuidor asignado por Gestopago", example = "83")
    @NotNull(message = "El identificador del distribuidor es obligatorio")
    @Positive(message = "El distribuidor debe ser positivo")
    private Integer idDistribuidor;

    @Schema(description = "Número telefónico o referencia del servicio a pagar", example = "5512345678")
    @NotBlank(message = "El teléfono o referencia es obligatorio")
    @Size(max = 100, message = "La referencia no puede tener más de 100 caracteres")
    private String referencia;

    @Schema(description = "Indicador operativo del producto", example = "T")
    @NotBlank(message = "La bandera del producto es obligatoria")
    private String bandera;

    @Schema(description = "PIN o clave de seguridad para autorizar la transacción", example = "Password123!")
    @NotBlank(message = "El PIN o clave de seguridad es obligatorio")
    @Size(min = 4, max = 100, message = "El PIN debe tener entre 4 y 100 caracteres")
    private String pin;

    @Schema(description = "Código UPC alfanumérico de exactamente 10 caracteres (opcional; si se omite se genera una cadena aleatoria)", example = "K7M2P9X4Q8")
    @Pattern(regexp = "^((?=.*[A-Za-z])[A-Za-z0-9]{10})?$", message = "El UPC debe ser una cadena alfanumérica de exactamente 10 caracteres (no solo números)")
    @Size(max = 10, message = "El UPC debe tener exactamente 10 caracteres alfanuméricos")
    private String upc;

    @Schema(description = "Clave única de idempotencia generada por el cliente", example = "tx-cli-20261028-001")
    @NotBlank(message = "La clave de idempotencia es obligatoria para garantizar la integridad de la operación")
    @Size(max = 100, message = "La clave de idempotencia no puede superar 100 caracteres")
    private String idempotencyKey;

    @Schema(description = "Token de autorización OTP de un solo uso generado al validar el código", example = "eyJhbGciOi...")
    private String otpAuthToken;

    @Schema(description = "Identificador del desafío OTP que autoriza la transacción", example = "a1b2c3d4-e5f6-7890-abcd-ef1234567890")
    private String otpDesafioId;
}
