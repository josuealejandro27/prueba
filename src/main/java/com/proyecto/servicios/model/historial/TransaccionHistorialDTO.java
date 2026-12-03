package com.proyecto.servicios.model.historial;

import com.proyecto.servicios.enums.EstadoTransaccion;
import com.proyecto.servicios.enums.TipoOperacion;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Información detallada de una compra o pago registrada localmente en PostgreSQL,
 * incluyendo todos los campos requeridos para renderizar el recibo o comprobante.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TransaccionHistorialDTO {

    @Schema(description = "Encabezado del comprobante según el estado", example = "PAGO RECHAZADO")
    private String tituloRecibo;

    @Schema(description = "Folio único de la transacción", example = "a1b2c3d4-e5f6-7890-abcd-ef1234567890")
    private String folio;

    @Schema(description = "Clave de idempotencia de la operación", example = "tx-cli-20261117-001")
    private String idempotencyKey;

    @Schema(description = "Número de cuenta bancaria con la que se realizó el pago", example = "1234567890123456")
    private String numeroCuenta;

    @Schema(description = "Número de cuenta de cargo enmascarado para el recibo", example = "************8591")
    private String cuentaCargoEnmascarada;

    @Schema(description = "Monto de la transacción", example = "200.00")
    private BigDecimal monto;

    @Schema(description = "Moneda de la transacción", example = "MXN")
    private String moneda;

    @Schema(description = "Tipo de operación financiera", example = "PAGO_SERVICIO")
    private TipoOperacion tipoOperacion;

    @Schema(description = "Estado actual de la transacción", example = "RECHAZADA")
    private EstadoTransaccion estado;

    @Schema(description = "ID del servicio en Gestopago", example = "2284")
    private Long idServicio;

    @Schema(description = "Nombre o marca del servicio", example = "ABIB")
    private String nombreServicio;

    @Schema(description = "ID del producto en Gestopago", example = "14303")
    private Long idProducto;

    @Schema(description = "Nombre comercial del producto adquirido", example = "ABIB 200")
    private String nombreProducto;

    @Schema(description = "Leyenda informativa del producto desde el catálogo", example = "Válido por 30 días en todo México")
    private String leyenda;

    @Schema(description = "URL del logotipo del servicio/producto para interfaces Web y Flutter",
            example = "https://gestopago.portalventas.net/logos/2284.png")
    private String logoUrl;

    @Schema(description = "Referencia o teléfono al que se aplicó el servicio", example = "1111111111")
    private String referencia;

    @Schema(description = "Código UPC alfanumérico de exactamente 10 caracteres", example = "K7M2P9X4Q8")
    private String upc;

    @Schema(description = "Autorización de Gestopago (-1 en rechazo/error o folio de autorización en éxito)", example = "-1")
    private String autorizacion;

    @Schema(description = "Folio de autorización devuelto por el proveedor Gestopago", example = "GP-987654321")
    private String folioProveedor;

    @Schema(description = "Código de respuesta del proveedor", example = "-1")
    private String codigoRespuestaProveedor;

    @Schema(description = "Mensaje descriptivo del resultado de la operación", example = "No se pudo completar el pago porque la API de Gestopago no funciona")
    private String mensajeProveedor;

    @Schema(description = "Respuesta descriptiva del proveedor para el comprobante", example = "Servicio no disponible a causa de origen no válido")
    private String respuestaProveedor;

    @Schema(description = "Fecha y hora de envío al proveedor", example = "2026-11-24T19:33:58")
    private LocalDateTime fechaEnvio;

    @Schema(description = "Fecha y hora de resolución del comprobante", example = "2026-11-25T01:33:00")
    private LocalDateTime fecha;

    @Schema(description = "Fecha y hora de registro de la transacción", example = "2026-11-17T18:30:00")
    private LocalDateTime fechaCreacion;

    @Schema(description = "Indica si el comprobante digital fue despachado por correo vía Brevo", example = "true")
    private Boolean reciboEnviadoPorCorreo;

    @Schema(description = "Correo electrónico al que se notificó o despachó el comprobante", example = "usuario@correo.com")
    private String correoNotificacion;
}
