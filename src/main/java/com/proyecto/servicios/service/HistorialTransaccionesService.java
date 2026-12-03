package com.proyecto.servicios.service;

import com.proyecto.servicios.model.historial.ConsultarHistorialRequest;
import com.proyecto.servicios.model.historial.DetalleHistorialRequest;
import com.proyecto.servicios.model.historial.HistorialPaginadoResponse;
import com.proyecto.servicios.model.historial.TransaccionHistorialDTO;

/**
 * Servicio para consultar el historial interno de compras y pagos de servicios
 * almacenado localmente en PostgreSQL con protección Anti-IDOR y enriquecimiento de catálogo.
 */
public interface HistorialTransaccionesService {

    /**
     * Consulta el historial paginado de transacciones del usuario autenticado con filtros opcionales.
     */
    HistorialPaginadoResponse consultarHistorial(ConsultarHistorialRequest request);

    /**
     * Obtiene el detalle de una transacción específica por su folio, validando la titularidad del usuario.
     */
    TransaccionHistorialDTO consultarDetalle(DetalleHistorialRequest request);
}

