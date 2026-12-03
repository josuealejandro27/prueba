package com.proyecto.servicios.model.historial;

import com.proyecto.servicios.enums.EstadoTransaccion;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Petición con filtros y paginación para consultar el historial de compras y pagos.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConsultarHistorialRequest {

    @Schema(description = "Número de cuenta bancaria opcional (si se omite, consulta todas las cuentas del usuario)",
            example = "1234567890123456")
    @Size(min = 16, max = 16, message = "El número de cuenta debe tener 16 dígitos")
    @Pattern(regexp = "^\\d{16}$", message = "El número de cuenta debe contener únicamente 16 dígitos numéricos")
    private String numeroCuenta;

    @Schema(description = "Identificador de servicio en Gestopago para filtrar (opcional)", example = "105")
    private Long idServicio;

    @Schema(description = "Estado de la transacción para filtrar (opcional)", example = "EXITOSA")
    private EstadoTransaccion estado;

    @Schema(description = "Fecha y hora de inicio del rango de búsqueda (opcional)", example = "2026-11-01T00:00:00")
    private LocalDateTime fechaInicio;

    @Schema(description = "Fecha y hora de fin del rango de búsqueda (opcional)", example = "2026-11-30T23:59:59")
    private LocalDateTime fechaFin;

    @Schema(description = "Número de página a consultar (inicia en 0)", example = "0", defaultValue = "0")
    @Min(value = 0, message = "El número de página no puede ser negativo")
    @Builder.Default
    private int pagina = 0;

    @Schema(description = "Cantidad de elementos por página (entre 1 y 100)", example = "10", defaultValue = "10")
    @Min(value = 1, message = "Debe solicitar al menos 1 elemento por página")
    @Max(value = 100, message = "No puede solicitar más de 100 elementos por página")
    @Builder.Default
    private int elementosPorPagina = 10;
}
