package com.proyecto.servicios.model.transacciones;

import com.proyecto.servicios.enums.EstadoTransaccion;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PagoResponse {

    @Schema(description = "Encabezado del comprobante según el estado de la transacción", example = "PAGO RECHAZADO")
    private String tituloRecibo;

    @Schema(description = "Folio único de la transacción", example = "f47ac10b-58cc-4372-a567-0e02b2c3d479")
    private String folio;

    @Schema(description = "Clave de idempotencia asociada", example = "tx-cli-20261028-001")
    private String idempotencyKey;

    @Schema(description = "Número de cuenta bancaria", example = "1234567890123456")
    private String numeroCuenta;

    @Schema(description = "Número de cuenta de cargo enmascarado para el recibo", example = "************8591")
    private String cuentaCargoEnmascarada;

    @Schema(description = "Monto de la transacción", example = "200.00")
    private BigDecimal monto;

    @Schema(description = "Moneda de la transacción", example = "MXN")
    private String moneda;

    @Schema(description = "Estado actual de la transacción", example = "EXITOSA")
    private EstadoTransaccion estado;

    @Schema(description = "Código UPC alfanumérico de exactamente 10 caracteres", example = "K7M2P9X4Q8")
    private String upc;

    @Schema(description = "Autorización del proveedor (-1 en rechazo/error o folio de autorización en éxito)", example = "-1")
    private String autorizacion;

    @Schema(description = "Código de respuesta retornado por el proveedor Gestopago", example = "-1")
    private String codigoRespuestaProveedor;

    @Schema(description = "Mensaje o descripción retornada por el proveedor", example = "TRANSACCION EXITOSA")
    private String mensajeProveedor;

    @Schema(description = "Respuesta descriptiva del proveedor para mostrar al pie del recibo", example = "No se pudo completar el pago porque la API de Gestopago no funciona o no está disponible")
    private String respuestaProveedor;

    @Schema(description = "Folio o ticket de autorización retornado por el proveedor", example = "AUT-987654")
    private String folioProveedor;

    @Schema(description = "Saldo disponible restante en la cuenta bancaria", example = "400.10")
    private BigDecimal saldoRestante;

    @Schema(description = "Fecha y hora de envío de la transacción al proveedor", example = "2026-11-24T19:33:58")
    private LocalDateTime fechaEnvio;

    @Schema(description = "Fecha y hora de resolución del comprobante", example = "2026-11-25T01:33:00")
    private LocalDateTime fecha;

    @Schema(description = "Fecha y hora de la transacción", example = "2026-10-28T22:15:00")
    private LocalDateTime fechaTransaccion;

    @Schema(description = "Nombre o categoría del servicio comercial", example = "ABIB")
    private String nombreServicio;

    @Schema(description = "Nombre comercial del producto", example = "ABIB 200")
    private String nombreProducto;

    @Schema(description = "Leyenda informativa del producto desde el catálogo", example = "Válido por 30 días en todo México")
    private String leyenda;

    @Schema(description = "Referencia o número telefónico de destino", example = "1111111111")
    private String referencia;

    @Schema(description = "Indica si el comprobante de transacción fue enviado por correo vía Brevo", example = "true")
    private boolean reciboEnviadoPorCorreo;

    @Schema(description = "Correo destinatario al que se notificó el comprobante", example = "usuario@correo.com")
    private String correoNotificacion;
}
