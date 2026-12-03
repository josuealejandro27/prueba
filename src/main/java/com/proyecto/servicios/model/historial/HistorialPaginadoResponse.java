package com.proyecto.servicios.model.historial;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Respuesta paginada para consultas de historial de transacciones.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HistorialPaginadoResponse {

    @Schema(description = "Página actual devuelta (0-indexed)", example = "0")
    private int paginaActual;

    @Schema(description = "Total de páginas disponibles con los filtros actuales", example = "5")
    private int totalPaginas;

    @Schema(description = "Total de registros encontrados", example = "48")
    private long totalElementos;

    @Schema(description = "Cantidad de elementos configurados por página", example = "10")
    private int elementosPorPagina;

    @Schema(description = "Lista de transacciones de la página actual")
    private List<TransaccionHistorialDTO> transacciones;
}

