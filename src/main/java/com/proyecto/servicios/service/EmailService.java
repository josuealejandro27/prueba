package com.proyecto.servicios.service;

import com.proyecto.servicios.enums.PropositoOtp;

/**
 * Servicio de notificaciones por correo electrónico transaccional para autenticación y 2FA vía Brevo.
 */
public interface EmailService {

    /**
     * Envía un código OTP de dos factores por correo electrónico vía Brevo.
     *
     * @param destinatario    Correo electrónico del usuario (Outlook, Gmail, Hotmail, etc.)
     * @param codigoOtp       Código numérico de 6 dígitos
     * @param proposito       Contexto u operación que requiere autorización (nombre o descripción)
     * @param expiraSegundos  Segundos de vigencia del código
     */
    void enviarCodigoOtp(String destinatario, String codigoOtp, String proposito, int expiraSegundos);

    /**
     * Sobrecarga para envío con enum PropositoOtp.
     */
    default void enviarCodigoOtp(String destinatario, String codigoOtp, PropositoOtp proposito) {
        enviarCodigoOtp(destinatario, codigoOtp, proposito != null ? proposito.name() : "AUTORIZACION", 300);
    }
}
