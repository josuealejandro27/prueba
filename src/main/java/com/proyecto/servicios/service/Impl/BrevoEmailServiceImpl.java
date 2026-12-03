package com.proyecto.servicios.service.Impl;

import com.proyecto.servicios.exception.UsuarioException;
import com.proyecto.servicios.model.transacciones.PagoResponse;
import com.proyecto.servicios.service.BrevoEmailService;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Implementación del servicio de correo para doble autenticación (2FA) restringido
 * exclusivamente a Brevo (API Transaccional v3 y SMTP Relay {@code smtp-relay.brevo.com}).
 * <p>
 * Rechaza cualquier intento de configurar un proveedor de envío distinto a Brevo, y
 * permite entregar los códigos de verificación y configuración de Google Authenticator
 * a cualquier correo válido del usuario (Outlook, Hotmail, Live, Gmail, institucionales, etc.).
 */
@Service
@Slf4j
public class BrevoEmailServiceImpl implements BrevoEmailService {

    private static final String PROVEEDOR_PERMITIDO = "BREVO";
    private static final String BREVO_SMTP_DOMAIN = "brevo.com";
    private static final String BREVO_DEFAULT_API_URL = "https://api.brevo.com/v3/smtp/email";
    private static final String VALOR_NO_DISPONIBLE = "N/A";
    private static final String MENSAJE_FALLO_PROVEEDOR_DEFECTO = "No se pudo completar el pago con el proveedor Gestopago (-1)";
    private static final Pattern PATRON_CORREO_VALIDO =
            Pattern.compile("^[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}$");

    private record EstadoReciboVisual(
            String etiqueta,
            String estadoDefecto,
            String colorPrimario,
            String colorFondoIcono,
            String colorBordeIcono,
            String iconoSimbolo,
            String colorAutorizacion,
            String fondoRespuesta,
            String bordeRespuesta,
            String textoRespuesta,
            String mensajeRespuestaDefecto,
            String autorizacionDefecto) {
    }

    private final JavaMailSender mailSender;
    private final com.fasterxml.jackson.databind.ObjectMapper objectMapper;
    private final String proveedorConfigurado;
    private final String smtpHost;
    private final String smtpUsername;
    private final String smtpPassword;
    private final String brevoApiKey;
    private final String brevoApiUrl;
    private final String remitenteCorreo;
    private final String remitenteNombre;
    private final HttpClient httpClient;

    @Autowired
    public BrevoEmailServiceImpl(
            @Autowired(required = false) JavaMailSender mailSender,
            @Autowired(required = false) com.fasterxml.jackson.databind.ObjectMapper objectMapper,
            @Value("${app.mail.provider:BREVO}") String proveedorConfigurado,
            @Value("${spring.mail.host:smtp-relay.brevo.com}") String smtpHost,
            @Value("${spring.mail.username:}") String smtpUsername,
            @Value("${spring.mail.password:}") String smtpPassword,
            @Value("${app.brevo.api-key:}") String brevoApiKey,
            @Value("${app.brevo.api-url:https://api.brevo.com/v3/smtp/email}") String brevoApiUrl,
            @Value("${app.mail.from:notificaciones@plataformabancaria.com}") String remitenteCorreo,
            @Value("${app.mail.from-name:Plataforma Comercio Bancario}") String remitenteNombre) {
        this.mailSender = mailSender;
        this.objectMapper = (objectMapper != null) ? objectMapper : new com.fasterxml.jackson.databind.ObjectMapper();
        this.proveedorConfigurado = proveedorConfigurado;
        this.smtpHost = smtpHost;
        this.smtpUsername = smtpUsername;
        this.smtpPassword = smtpPassword;
        this.brevoApiKey = brevoApiKey;
        this.brevoApiUrl = (brevoApiUrl != null && !brevoApiUrl.isBlank()) ? brevoApiUrl.trim() : BREVO_DEFAULT_API_URL;
        this.remitenteCorreo = remitenteCorreo;
        this.remitenteNombre = remitenteNombre;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    public BrevoEmailServiceImpl(
            JavaMailSender mailSender,
            String proveedorConfigurado,
            String smtpHost,
            String smtpUsername,
            String smtpPassword,
            String brevoApiKey,
            String brevoApiUrl,
            String remitenteCorreo,
            String remitenteNombre) {
        this(mailSender, null, proveedorConfigurado, smtpHost, smtpUsername, smtpPassword,
                brevoApiKey, brevoApiUrl, remitenteCorreo, remitenteNombre);
    }

    @Override
    public void validarProveedorExclusivoBrevo() {
        if (proveedorConfigurado == null || !PROVEEDOR_PERMITIDO.equalsIgnoreCase(proveedorConfigurado.trim())) {
            throw new UsuarioException(
                    "PROVEEDOR_CORREO_NO_PERMITIDO",
                    "Solo se permite Brevo como proveedor de envío de correos de autenticación (proveedor configurado: "
                            + proveedorConfigurado + ")",
                    HttpStatus.BAD_REQUEST
            );
        }

        if (smtpHost == null || smtpHost.isBlank()
                || !smtpHost.trim().toLowerCase(Locale.ROOT).endsWith(BREVO_SMTP_DOMAIN)) {
            throw new UsuarioException(
                    "PROVEEDOR_CORREO_NO_PERMITIDO",
                    "El servidor SMTP debe pertenecer exclusivamente a Brevo (smtp-relay.brevo.com). Host rechazado: " + smtpHost,
                    HttpStatus.BAD_REQUEST
            );
        }

        if (!brevoApiUrl.toLowerCase(Locale.ROOT).contains(BREVO_SMTP_DOMAIN)
                && !brevoApiUrl.startsWith("http://localhost")) {
            throw new UsuarioException(
                    "PROVEEDOR_CORREO_NO_PERMITIDO",
                    "El endpoint de API de correo debe pertenecer exclusivamente a Brevo (api.brevo.com)",
                    HttpStatus.BAD_REQUEST
            );
        }
    }

    @Override
    public boolean enviarCodigo2Fa(String correoDestino,
                                   String nombreUsuario,
                                   String codigoOtp,
                                   String proposito,
                                   String totpSecret,
                                   String otpAuthUri) {
        validarProveedorExclusivoBrevo();

        if (correoDestino == null || !PATRON_CORREO_VALIDO.matcher(correoDestino.trim()).matches()) {
            throw new UsuarioException(
                    "CORREO_DESTINO_INVALIDO",
                    "El correo electrónico destinatario no tiene un formato válido para recibir la segunda autenticación",
                    HttpStatus.BAD_REQUEST
            );
        }

        String destinatario = correoDestino.trim();
        String nombreVisible = (nombreUsuario != null && !nombreUsuario.isBlank()) ? nombreUsuario.trim() : destinatario;
        String asunto = "Código de Doble Autenticación (2FA) - " + codigoOtp;
        String contenidoHtml = construirPlantillaHtml(nombreVisible, codigoOtp, proposito, totpSecret, otpAuthUri);

        // 1. Priorizar API Transaccional HTTP de Brevo (funciona en Render sin bloqueo de puertos SMTP)
        if (brevoApiKey != null && !brevoApiKey.isBlank()) {
            boolean enviadoApi = enviarPorBrevoApi(destinatario, nombreVisible, asunto, contenidoHtml);
            if (enviadoApi) {
                return true;
            }
        }

        // 2. Envío mediante Brevo SMTP Relay (smtp-relay.brevo.com:587)
        if (mailSender != null && smtpUsername != null && !smtpUsername.isBlank()
                && smtpPassword != null && !smtpPassword.isBlank()) {
            return enviarPorBrevoSmtp(destinatario, asunto, contenidoHtml);
        }

        log.info("Notificación 2FA preparada vía Brevo para destinatario={} (propósito={}). "
                + "Configure BREVO_API_KEY o BREVO_SMTP_USER/BREVO_SMTP_PASSWORD para despacho externo.",
                destinatario, proposito);
        return false;
    }

    @Override
    public boolean enviarReciboTransaccion(String correoDestino,
                                           String nombreUsuario,
                                           PagoResponse recibo,
                                           String nombreServicio,
                                           String nombreProducto,
                                           String referencia) {
        validarProveedorExclusivoBrevo();

        String destinatario = validarYNormalizarCorreo(
                correoDestino,
                "El correo electrónico destinatario no tiene un formato válido para enviar el comprobante"
        );
        String nombreVisible = primerNoVacio(destinatario, nombreUsuario);
        EstadoReciboVisual visual = resolverEstadoVisual(recibo);
        String folio = resolverFolio(recibo);
        String asunto = "Comprobante de " + visual.etiqueta() + " - Folio: " + folio;

        String contenidoHtml = construirPlantillaReciboHtml(
                nombreVisible,
                recibo,
                nombreServicio,
                nombreProducto,
                referencia,
                visual
        );

        if (enviarPorApiSiConfigurado(destinatario, nombreVisible, asunto, contenidoHtml)) {
            log.info("Comprobante oficial de pago (folio={}) enviado exitosamente vía Brevo API a {}", folio, destinatario);
            return true;
        }

        if (enviarPorSmtpSiConfigurado(destinatario, asunto, contenidoHtml)) {
            log.info("Comprobante oficial de pago (folio={}) enviado exitosamente vía Brevo SMTP a {}", folio, destinatario);
            return true;
        }

        log.info("Comprobante de transacción preparado vía Brevo para destinatario={} (folio={}, estado={}). "
                + "Configure BREVO_API_KEY o BREVO_SMTP_USER/BREVO_SMTP_PASSWORD para despacho externo.",
                destinatario, folio, resolverEstadoRaw(recibo, visual.estadoDefecto()));
        return false;
    }

    private String validarYNormalizarCorreo(String correoDestino, String mensajeError) {
        if (correoDestino == null || !PATRON_CORREO_VALIDO.matcher(correoDestino.trim()).matches()) {
            throw new UsuarioException("CORREO_DESTINO_INVALIDO", mensajeError, HttpStatus.BAD_REQUEST);
        }
        return correoDestino.trim();
    }

    private boolean enviarPorApiSiConfigurado(String destinatario, String nombreVisible, String asunto, String contenidoHtml) {
        if (brevoApiKey == null || brevoApiKey.isBlank()) {
            return false;
        }
        return enviarPorBrevoApi(destinatario, nombreVisible, asunto, contenidoHtml);
    }

    private boolean enviarPorSmtpSiConfigurado(String destinatario, String asunto, String contenidoHtml) {
        if (mailSender == null || smtpUsername == null || smtpUsername.isBlank()
                || smtpPassword == null || smtpPassword.isBlank()) {
            return false;
        }
        return enviarPorBrevoSmtp(destinatario, asunto, contenidoHtml);
    }

    private EstadoReciboVisual resolverEstadoVisual(PagoResponse recibo) {
        String estadoStr = resolverEstadoRaw(recibo, "RECHAZADA");
        if ("EXITOSA".equalsIgnoreCase(estadoStr) || "APROBADA".equalsIgnoreCase(estadoStr)) {
            return new EstadoReciboVisual(
                    "PAGO EXITOSO",
                    "EXITOSA",
                    "#059669",
                    "#DCFCE7",
                    "#10B981",
                    "&#10004;",
                    "#059669",
                    "#f0fdf4",
                    "#bbf7d0",
                    "#166534",
                    "Operación procesada exitosamente",
                    "GP-AUTORIZADO"
            );
        }
        if ("TIMEOUT".equalsIgnoreCase(estadoStr)) {
            return new EstadoReciboVisual(
                    "PAGO EN CUSTODIA",
                    "TIMEOUT",
                    "#D97706",
                    "#FEF3C7",
                    "#F59E0B",
                    "&#9201;",
                    "#dc2626",
                    "#fffbeb",
                    "#fde68a",
                    "#92400e",
                    MENSAJE_FALLO_PROVEEDOR_DEFECTO,
                    "-1"
            );
        }
        return new EstadoReciboVisual(
                "PAGO RECHAZADO",
                "RECHAZADA",
                "#DC2626",
                "#FEE2E2",
                "#EF4444",
                "&#10006;",
                "#dc2626",
                "#fef2f2",
                "#fecaca",
                "#991b1b",
                MENSAJE_FALLO_PROVEEDOR_DEFECTO,
                "-1"
        );
    }

    private boolean enviarPorBrevoApi(String destinatario, String nombreDestino, String asunto, String contenidoHtml) {
        try {
            String senderName = (remitenteNombre != null && !remitenteNombre.isBlank()) ? remitenteNombre.trim() : "GestoPago";
            String senderEmail = (remitenteCorreo != null && !remitenteCorreo.isBlank()) ? remitenteCorreo.trim() : "notificaciones@gestopago.com";
            String toName = (nombreDestino != null && !nombreDestino.isBlank()) ? nombreDestino.trim() : destinatario;
            String toEmail = (destinatario != null) ? destinatario.trim() : "";
            String subj = (asunto != null && !asunto.isBlank()) ? asunto.trim() : "Notificación GestoPago";
            String html = (contenidoHtml != null) ? contenidoHtml : "";

            java.util.Map<String, Object> payload = java.util.Map.of(
                    "sender", java.util.Map.of("name", senderName, "email", senderEmail),
                    "to", java.util.List.of(java.util.Map.of("email", toEmail, "name", toName)),
                    "subject", subj,
                    "htmlContent", html
            );

            String payloadJson = (objectMapper != null ? objectMapper : new com.fasterxml.jackson.databind.ObjectMapper())
                    .writeValueAsString(payload);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(brevoApiUrl))
                    .timeout(Duration.ofSeconds(10))
                    .header("accept", "application/json")
                    .header("content-type", "application/json")
                    .header("api-key", brevoApiKey.trim())
                    .POST(HttpRequest.BodyPublishers.ofString(payloadJson, StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                log.info("Correo enviado exitosamente mediante Brevo API a {} (asunto='{}')", destinatario, asunto);
                return true;
            }
            log.warn("Brevo API respondió con estado HTTP {} al enviar correo a {}: {}",
                    response.statusCode(), destinatario, response.body());
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("Envío por Brevo API interrumpido para {}: {}", destinatario, e.getMessage());
            return false;
        } catch (Exception e) {
            log.error("Error al enviar correo mediante Brevo API a {}: {}", destinatario, e.getMessage());
            return false;
        }
    }

    private boolean enviarPorBrevoSmtp(String destinatario, String asunto, String contenidoHtml) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
            helper.setFrom(remitenteCorreo, remitenteNombre);
            helper.setTo(destinatario);
            helper.setSubject(asunto);
            helper.setText(contenidoHtml, true);
            mailSender.send(message);
            log.info("Correo 2FA enviado exitosamente mediante Brevo SMTP ({}) a {}", smtpHost, destinatario);
            return true;
        } catch (Exception e) {
            log.error("Error al enviar correo 2FA mediante Brevo SMTP a {}: {}", destinatario, e.getMessage());
            return false;
        }
    }

    private String construirPlantillaHtml(String nombreUsuario,
                                          String codigoOtp,
                                          String proposito,
                                          String totpSecret,
                                          String otpAuthUri) {
        return "<div style='font-family:Arial,sans-serif;max-width:600px;margin:0 auto;padding:20px;border:1px solid #e0e0e0;border-radius:8px;'>"
                + "<h2 style='color:#1a365d;'>Verificación de Doble Autenticación (2FA)</h2>"
                + "<p>Hola <strong>" + nombreUsuario + "</strong>,</p>"
                + "<p>Se ha solicitado un código de verificación para la operación: <strong>" + proposito + "</strong>.</p>"
                + "<div style='background:#f7fafc;padding:16px;text-align:center;border-radius:6px;margin:20px 0;'>"
                + "<span style='font-size:32px;font-weight:bold;letter-spacing:6px;color:#2b6cb0;'>" + codigoOtp + "</span>"
                + "</div>"
                + "<p>Este código tiene una vigencia de <strong>5 minutos</strong> y es de un solo uso.</p>"
                + "<hr style='border:none;border-top:1px solid #e2e8f0;margin:20px 0;'/>"
                + "<h3 style='color:#2d3748;font-size:16px;'>Vinculación con Google Authenticator</h3>"
                + "<p style='font-size:14px;color:#4a5568;'>También puedes validar tus operaciones con la app <strong>Google Authenticator</strong> ingresando tu llave secreta:</p>"
                + "<p style='background:#edf2f7;padding:10px;font-family:monospace;font-size:15px;border-radius:4px;'><strong>"
                + (totpSecret != null ? totpSecret : "") + "</strong></p>"
                + "<p style='font-size:12px;color:#718096;word-break:break-all;'>URI TOTP: " + (otpAuthUri != null ? otpAuthUri : "") + "</p>"
                + "</div>";
    }

    private String construirPlantillaReciboHtml(String nombreUsuario,
                                                PagoResponse recibo,
                                                String nombreServicio,
                                                String nombreProducto,
                                                String referencia,
                                                EstadoReciboVisual visual) {
        String montoFormateado = formatearMonto(recibo);
        String moneda = resolverMoneda(recibo);
        String folio = resolverFolio(recibo);
        String srvNombre = primerNoVacio("Servicio Comercial", nombreProducto, nombreServicio);
        String catNombre = primerNoVacio(srvNombre, nombreServicio);
        String refVal = resolverReferencia(recibo, referencia);
        String cuentaCargo = resolverCuentaCargo(recibo);
        String upcVal = resolverUpc(recibo);
        String authVal = resolverAutorizacion(recibo, visual.autorizacionDefecto());
        String estadoRaw = resolverEstadoRaw(recibo, visual.estadoDefecto());
        String fechaEnvioStr = formatearFecha(recibo != null ? recibo.getFechaEnvio() : null, true);
        String fechaResStr = formatearFecha(resolverFechaResolucion(recibo), false);
        String leyendaProducto = resolverLeyenda(recibo);
        String respuestaProv = resolverRespuestaProveedor(recibo, visual.mensajeRespuestaDefecto());

        return "<div style='font-family:-apple-system,BlinkMacSystemFont,\"Segoe UI\",Roboto,Helvetica,Arial,sans-serif;max-width:500px;margin:24px auto;background:#ffffff;border-radius:18px;border:1.5px solid " + visual.colorBordeIcono() + "55;box-shadow:0 10px 25px rgba(0,0,0,0.07);overflow:hidden;padding:28px 24px;'>"
                + "  <div style='text-align:center;margin-bottom:12px;'>"
                + "    <div style='display:inline-block;width:56px;height:56px;line-height:56px;border-radius:50%;background:" + visual.colorFondoIcono() + ";border:2px solid " + visual.colorBordeIcono() + ";font-size:28px;color:" + visual.colorPrimario() + ";text-align:center;'>"
                +        visual.iconoSimbolo()
                + "    </div>"
                + "  </div>"
                + "  <h2 style='text-align:center;margin:0 0 6px 0;font-size:20px;font-weight:900;letter-spacing:0.5px;color:" + visual.colorPrimario() + ";'>" + visual.etiqueta() + "</h2>"
                + "  <div style='text-align:center;margin:10px 0 14px 0;'>"
                + "    <span style='display:inline-block;background:#f8fafc;border:1px solid #e2e8f0;border-radius:30px;padding:6px 18px;font-size:24px;font-weight:900;color:#0f172a;'>"
                +        montoFormateado + " " + moneda
                + "    </span>"
                + "  </div>"
                + "  <div style='text-align:center;margin-bottom:18px;'>"
                + "    <span style='display:inline-block;background:#f1f5f9;border:1px solid #cbd5e1;border-radius:12px;padding:4px 14px;font-size:12px;font-weight:700;color:#334155;'>"
                +        catNombre
                + "    </span>"
                + "  </div>"
                + "  <p style='margin:0 0 16px 0;font-size:13px;color:#475569;text-align:center;line-height:1.5;'>"
                + "    Hola <strong>" + nombreUsuario + "</strong>, te enviamos el comprobante digital de tu operación realizada en GestoPago."
                + "  </p>"
                + "  <hr style='border:none;border-top:1px solid #e2e8f0;margin:14px 0;'/>"
                + "  <table style='width:100%;border-collapse:collapse;font-size:12px;color:#334155;'>"
                + "    <tr>"
                + "      <td style='padding:6px 0;color:#64748b;font-weight:600;width:40%;'>Folio:</td>"
                + "      <td style='padding:6px 0;font-family:monospace;font-size:12px;color:#0284c7;font-weight:700;word-break:break-all;'>" + folio + "</td>"
                + "    </tr>"
                + "    <tr>"
                + "      <td style='padding:6px 0;color:#64748b;font-weight:600;'>Servicio:</td>"
                + "      <td style='padding:6px 0;font-weight:700;color:#0f172a;'>" + srvNombre + "</td>"
                + "    </tr>"
                + "    <tr>"
                + "      <td style='padding:6px 0;color:#64748b;font-weight:600;'>Referencia:</td>"
                + "      <td style='padding:6px 0;font-weight:700;color:#0f172a;font-family:monospace;'>" + refVal + "</td>"
                + "    </tr>"
                + "    <tr>"
                + "      <td style='padding:6px 0;color:#64748b;font-weight:600;'>Cuenta de cargo:</td>"
                + "      <td style='padding:6px 0;font-family:monospace;font-weight:700;color:#0f172a;'>" + cuentaCargo + "</td>"
                + "    </tr>"
                + "    <tr>"
                + "      <td style='padding:6px 0;color:#64748b;font-weight:600;'>UPC:</td>"
                + "      <td style='padding:6px 0;font-family:monospace;font-weight:700;color:#0f172a;'>" + upcVal + "</td>"
                + "    </tr>"
                + "    <tr>"
                + "      <td style='padding:6px 0;color:#64748b;font-weight:600;'>Autorización:</td>"
                + "      <td style='padding:6px 0;font-weight:800;font-family:monospace;color:" + visual.colorAutorizacion() + ";'>" + authVal + "</td>"
                + "    </tr>"
                + "    <tr>"
                + "      <td style='padding:6px 0;color:#64748b;font-weight:600;'>Fecha de envío:</td>"
                + "      <td style='padding:6px 0;color:#334155;font-weight:600;'>" + fechaEnvioStr + "</td>"
                + "    </tr>"
                + "    <tr>"
                + "      <td style='padding:6px 0;color:#64748b;font-weight:600;'>Fecha:</td>"
                + "      <td style='padding:6px 0;color:#334155;font-weight:600;'>" + fechaResStr + "</td>"
                + "    </tr>"
                + "    <tr>"
                + "      <td style='padding:6px 0;color:#64748b;font-weight:600;'>Estado:</td>"
                + "      <td style='padding:6px 0;'>"
                + "        <span style='background:" + visual.colorFondoIcono() + ";color:" + visual.colorPrimario() + ";border:1px solid " + visual.colorBordeIcono() + ";padding:2px 10px;border-radius:20px;font-size:11px;font-weight:800;display:inline-block;'>"
                +            estadoRaw
                + "        </span>"
                + "      </td>"
                + "    </tr>"
                + "  </table>"
                + "  <div style='margin-top:14px;padding:12px;background:#f8fafc;border:1px solid #cbd5e1;border-radius:10px;font-size:11.5px;color:#334155;'>"
                + "    <strong>Leyenda del producto:</strong> " + leyendaProducto
                + "  </div>"
                + "  <div style='margin-top:12px;padding:12px;background:" + visual.fondoRespuesta() + ";border:1px solid " + visual.bordeRespuesta() + ";border-radius:10px;font-size:11.5px;color:" + visual.textoRespuesta() + ";'>"
                + "    <strong>Respuesta del proveedor:</strong> " + respuestaProv
                + "  </div>"
                + "  <hr style='border:none;border-top:1px solid #e2e8f0;margin:20px 0 14px 0;'/>"
                + "  <p style='margin:0;font-size:11px;color:#94a3b8;text-align:center;'>"
                + "    Este comprobante digital es una notificación oficial y fue generado automáticamente por la Plataforma GestoPago."
                + "  </p>"
                + "</div>";
    }

    private static String primerNoVacio(String fallback, String... candidatos) {
        if (candidatos != null) {
            for (String candidato : candidatos) {
                if (candidato != null && !candidato.isBlank()) {
                    return candidato.trim();
                }
            }
        }
        return fallback;
    }

    private static String formatearMonto(PagoResponse recibo) {
        if (recibo == null || recibo.getMonto() == null) {
            return "$0.00";
        }
        NumberFormat nf = NumberFormat.getCurrencyInstance(new Locale("es", "MX"));
        return nf.format(recibo.getMonto());
    }

    private static String resolverMoneda(PagoResponse recibo) {
        if (recibo != null && recibo.getMoneda() != null && !recibo.getMoneda().isBlank()) {
            return recibo.getMoneda();
        }
        return "MXN";
    }

    private static String resolverFolio(PagoResponse recibo) {
        if (recibo != null && recibo.getFolio() != null && !recibo.getFolio().isBlank()) {
            return recibo.getFolio();
        }
        return VALOR_NO_DISPONIBLE;
    }

    private static String resolverReferencia(PagoResponse recibo, String referencia) {
        String refRecibo = recibo != null ? recibo.getReferencia() : null;
        return primerNoVacio(VALOR_NO_DISPONIBLE, referencia, refRecibo);
    }

    private static String resolverCuentaCargo(PagoResponse recibo) {
        if (recibo == null) {
            return VALOR_NO_DISPONIBLE;
        }
        if (recibo.getCuentaCargoEnmascarada() != null && !recibo.getCuentaCargoEnmascarada().isBlank()) {
            return recibo.getCuentaCargoEnmascarada();
        }
        if (recibo.getNumeroCuenta() != null && !recibo.getNumeroCuenta().isBlank()) {
            return enmascararCuenta(recibo.getNumeroCuenta());
        }
        return VALOR_NO_DISPONIBLE;
    }

    private static String resolverUpc(PagoResponse recibo) {
        return primerNoVacio(VALOR_NO_DISPONIBLE, recibo != null ? recibo.getUpc() : null);
    }

    private static String resolverLeyenda(PagoResponse recibo) {
        if (recibo != null && recibo.getLeyenda() != null && !recibo.getLeyenda().isBlank()) {
            String limpia = recibo.getLeyenda()
                    .replace("<![CDATA[", "")
                    .replace("]]>", "")
                    .trim();
            if (!limpia.isBlank()) {
                return escaparHtml(limpia);
            }
        }
        return "Servicio operado vía GestoPago. Conserva este comprobante para cualquier aclaración.";
    }

    private static String escaparHtml(String texto) {
        if (texto == null) {
            return "";
        }
        return texto
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    private static String resolverAutorizacion(PagoResponse recibo, String autorizacionDefecto) {
        return primerNoVacio(autorizacionDefecto, recibo != null ? recibo.getAutorizacion() : null);
    }

    private static String resolverEstadoRaw(PagoResponse recibo, String estadoDefecto) {
        if (recibo != null && recibo.getEstado() != null) {
            return recibo.getEstado().name();
        }
        return estadoDefecto;
    }

    private static LocalDateTime resolverFechaResolucion(PagoResponse recibo) {
        if (recibo == null) {
            return null;
        }
        return recibo.getFecha() != null ? recibo.getFecha() : recibo.getFechaTransaccion();
    }

    private static String resolverRespuestaProveedor(PagoResponse recibo, String mensajeDefecto) {
        if (recibo == null) {
            return mensajeDefecto;
        }
        String resp = primerNoVacio(mensajeDefecto, recibo.getRespuestaProveedor(), recibo.getMensajeProveedor());
        return TransaccionPersistenceHelper.sanitizarMensajeProveedor(resp);
    }

    private static String formatearFecha(LocalDateTime ldt, boolean incluirSegundos) {
        if (ldt == null) {
            return "N/A";
        }
        try {
            String patron = incluirSegundos ? "dd MMM yyyy, hh:mm:ss a" : "dd MMM yyyy, hh:mm a";
            DateTimeFormatter dtf = DateTimeFormatter.ofPattern(patron, new Locale("es", "MX"));
            return ldt.format(dtf);
        } catch (Exception e) {
            return ldt.toString();
        }
    }

    private static String enmascararCuenta(String numeroCuenta) {
        if (numeroCuenta == null || numeroCuenta.isBlank()) {
            return "N/A";
        }
        String limpia = numeroCuenta.trim();
        if (limpia.length() <= 4) {
            return limpia;
        }
        return "*".repeat(limpia.length() - 4) + limpia.substring(limpia.length() - 4);
    }

    private static String escaparJson(String texto) {
        if (texto == null) {
            return "";
        }
        return texto
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "");
    }
}
