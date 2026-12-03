package com.proyecto.servicios.service;

import com.proyecto.servicios.enums.EstadoTransaccion;
import com.proyecto.servicios.exception.UsuarioException;
import com.proyecto.servicios.model.transacciones.PagoResponse;
import com.proyecto.servicios.service.Impl.BrevoEmailServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSender;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class BrevoEmailServiceTest {

    private BrevoEmailServiceImpl brevoEmailService;
    private JavaMailSender mailSenderMock;

    @BeforeEach
    void setUp() {
        mailSenderMock = mock(JavaMailSender.class);
        brevoEmailService = new BrevoEmailServiceImpl(
                mailSenderMock,
                "BREVO",
                "smtp-relay.brevo.com",
                "smtp_user@mail.com",
                "smtp_password",
                "xkeysib-dummy-test-key",
                "https://api.brevo.com/v3/smtp/email",
                "notificaciones@plataformabancaria.com",
                "Plataforma Comercio Bancario"
        );
    }

    @Test
    @DisplayName("validarProveedorExclusivoBrevo acepta configuración válida de Brevo")
    void testValidarProveedorExclusivoBrevo_Exito() {
        assertDoesNotThrow(() -> brevoEmailService.validarProveedorExclusivoBrevo());
    }

    @Test
    @DisplayName("validarProveedorExclusivoBrevo rechaza proveedores distintos a Brevo")
    void testValidarProveedorExclusivoBrevo_Rechazo() {
        BrevoEmailServiceImpl servicioInvalido = new BrevoEmailServiceImpl(
                mailSenderMock,
                "SENDGRID",
                "smtp.sendgrid.net",
                "user",
                "pass",
                "key",
                "https://api.brevo.com/v3/smtp/email",
                "from@mail.com",
                "Nombre"
        );
        UsuarioException ex = assertThrows(UsuarioException.class, servicioInvalido::validarProveedorExclusivoBrevo);
        assertEquals("PROVEEDOR_CORREO_NO_PERMITIDO", ex.getCode());
    }

    @Test
    @DisplayName("enviarReciboTransaccion rechaza formato de correo inválido")
    void testEnviarReciboTransaccion_CorreoInvalido() {
        PagoResponse recibo = PagoResponse.builder()
                .folio("d2199133-5b22-4695-8d36-fcba42f044be")
                .estado(EstadoTransaccion.RECHAZADA)
                .monto(new BigDecimal("200.00"))
                .build();

        UsuarioException ex = assertThrows(UsuarioException.class, () ->
                brevoEmailService.enviarReciboTransaccion(
                        "correo_invalido_sin_arroba",
                        "Josué Esparza",
                        recibo,
                        "ABIB",
                        "ABIB 200",
                        "1111111111"
                )
        );
        assertEquals("CORREO_DESTINO_INVALIDO", ex.getCode());
    }

    @Test
    @DisplayName("enviarReciboTransaccion procesa y formatea recibo exitoso y rechazado sin excepciones")
    void testEnviarReciboTransaccion_FormateoValido() {
        PagoResponse reciboRechazado = PagoResponse.builder()
                .tituloRecibo("PAGO RECHAZADO")
                .folio("d2199133-5b22-4695-8d36-fcba42f044be")
                .numeroCuenta("8052554107218591")
                .cuentaCargoEnmascarada("************8591")
                .monto(new BigDecimal("200.00"))
                .moneda("MXN")
                .estado(EstadoTransaccion.RECHAZADA)
                .upc("GPZ8315ZT1")
                .leyenda("Válido por 30 días en todo México")
                .autorizacion("-1")
                .respuestaProveedor("Servicio no disponible a causa de origen no válido")
                .fechaEnvio(LocalDateTime.of(2026, 11, 24, 19, 33, 58))
                .fecha(LocalDateTime.of(2026, 11, 25, 1, 33, 0))
                .build();

        // No debe lanzar excepciones al generar la plantilla HTML del recibo rechazado
        assertDoesNotThrow(() ->
                brevoEmailService.enviarReciboTransaccion(
                        "cliente@outlook.com",
                        "Josué Esparza",
                        reciboRechazado,
                        "ABIB",
                        "ABIB 200",
                        "1111111111"
                )
        );

        PagoResponse reciboExitoso = PagoResponse.builder()
                .tituloRecibo("PAGO EXITOSO")
                .folio("a1b2c3d4-5b22-4695-8d36-fcba42f044be")
                .numeroCuenta("8052554107218591")
                .cuentaCargoEnmascarada("************8591")
                .monto(new BigDecimal("100.00"))
                .moneda("MXN")
                .estado(EstadoTransaccion.EXITOSA)
                .upc("K7M2P9X4Q8")
                .leyenda("Incluye datos y redes sociales por 30 días")
                .autorizacion("AUT-123456")
                .respuestaProveedor("TRANSACCION EXITOSA")
                .fechaEnvio(LocalDateTime.now())
                .fecha(LocalDateTime.now())
                .build();

        // No debe lanzar excepciones al generar la plantilla HTML del recibo exitoso
        assertDoesNotThrow(() ->
                brevoEmailService.enviarReciboTransaccion(
                        "cliente@gmail.com",
                        "Josué Esparza",
                        reciboExitoso,
                        "Telcel",
                        "Paquete Amigo Sin Límite 100",
                        "4181234567"
                )
        );
    }
}
