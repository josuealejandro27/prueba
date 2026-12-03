package com.proyecto.servicios.service;

/**
 * Servicio dedicado al envío de notificaciones de segundo factor de autenticación (2FA / OTP)
 * exclusivamente a través de la infraestructura de Brevo (anteriormente Sendinblue).
 * Compatible con destinatarios en Outlook, Hotmail, Live, Gmail, Yahoo y dominios empresariales.
 */
public interface BrevoEmailService {

    /**
     * Valida que el proveedor configurado sea estrictamente Brevo y envía el código de
     * doble autenticación (código de 6 dígitos + llave/URI de Google Authenticator) al correo del usuario.
     *
     * @param correoDestino dirección de correo válida del usuario (Outlook, Gmail, etc.).
     * @param nombreUsuario nombre del titular o usuario.
     * @param codigoOtp     código de 6 dígitos generado para el desafío.
     * @param proposito     propósito de la operación (ej. LOGIN_2FA, PAGO_SERVICIO).
     * @param totpSecret    secreto Base32 para Google Authenticator.
     * @param otpAuthUri    URI estándar otpauth://totp/... para Google Authenticator.
     * @return {@code true} si el correo fue despachado a Brevo o registrado exitosamente.
     */
    boolean enviarCodigo2Fa(String correoDestino,
                            String nombreUsuario,
                            String codigoOtp,
                            String proposito,
                            String totpSecret,
                            String otpAuthUri);

    /**
     * Envía el comprobante digital de transacción (exitoso, rechazado o timeout)
     * directamente al correo del usuario mediante Brevo (API o SMTP relay).
     *
     * @param correoDestino dirección de correo del cliente.
     * @param nombreUsuario nombre del titular de la cuenta.
     * @param recibo        datos consolidados de la transacción financiera.
     * @param nombreServicio nombre del servicio (ej. "ABIB").
     * @param nombreProducto nombre del producto (ej. "ABIB 200").
     * @param referencia     referencia o teléfono pagado.
     * @return {@code true} si el correo fue aceptado/enviado exitosamente por Brevo.
     */
    boolean enviarReciboTransaccion(String correoDestino,
                                    String nombreUsuario,
                                    com.proyecto.servicios.model.transacciones.PagoResponse recibo,
                                    String nombreServicio,
                                    String nombreProducto,
                                    String referencia);

    /**
     * Verifica que la configuración del servidor de correo corresponda exclusivamente a Brevo.
     */
    void validarProveedorExclusivoBrevo();
}
