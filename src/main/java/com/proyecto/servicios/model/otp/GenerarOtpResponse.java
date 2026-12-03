package com.proyecto.servicios.model.otp;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Respuesta devuelta tras la generación exitosa de un desafío OTP de doble autenticación (2FA)
 * enviado por correo vía Brevo y compatible con Google Authenticator (TOTP).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GenerarOtpResponse {

    @Schema(description = "Identificador único del desafío OTP (UUID)", example = "b89e7a2b-6c41-4c6e-8271-9c86a345de82")
    private String desafioId;

    @Schema(description = "Propósito asociado", example = "PAGO_SERVICIO")
    private String proposito;

    @Schema(description = "Operación asociada", example = "OP-20261117-001")
    private String operacionId;

    @Schema(description = "Tiempo de vigencia restante en segundos", example = "300")
    private long expiraEnSegundos;

    @Schema(description = "Número máximo de intentos permitidos antes del bloqueo", example = "3")
    private int maxIntentos;

    @Schema(description = "Código generado para pruebas y validación en simulación de entorno (6 dígitos)", example = "492810")
    private String codigoSimulado;

    @Schema(description = "Correo electrónico destinatario donde se envió el código 2FA (Outlook, Gmail, etc.)", example = "usuario@outlook.com")
    private String correoDestino;

    @Schema(description = "Proveedor de correo exclusivo utilizado", example = "BREVO")
    private String proveedorCorreo;

    @Schema(description = "Indica si el correo fue despachado al proveedor Brevo", example = "true")
    private boolean enviadoPorCorreo;

    @Schema(description = "Llave secreta Base32 para configurar en Google Authenticator", example = "JBSWY3DPEHPK3PXP")
    private String totpSecret;

    @Schema(description = "URI otpauth://totp/... para generar QR de Google Authenticator", example = "otpauth://totp/PlataformaComercioBancario:usuario@outlook.com?secret=...")
    private String otpAuthUri;

    @Schema(description = "Mensaje descriptivo", example = "Código de autenticación generado y enviado por correo vía Brevo")
    private String mensaje;
}
