package com.proyecto.servicios.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.proyecto.servicios.enums.PropositoOtp;
import com.proyecto.servicios.exception.GlobalExceptionHandler;
import com.proyecto.servicios.model.otp.GenerarOtpRequest;
import com.proyecto.servicios.model.otp.GenerarOtpResponse;
import com.proyecto.servicios.model.otp.ValidarOtpRequest;
import com.proyecto.servicios.model.otp.ValidarOtpResponse;
import com.proyecto.servicios.service.OtpService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import java.math.BigDecimal;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class OtpControllerTest {

    @Mock
    private OtpService otpService;

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());

        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();

        mockMvc = MockMvcBuilders
                .standaloneSetup(new OtpController(otpService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .setValidator(validator)
                .build();
    }

    @Test
    @DisplayName("POST /otp/generar - Exitoso con propósito y operación")
    void debeGenerarOtpExitosamente() throws Exception {
        GenerarOtpRequest request = GenerarOtpRequest.builder()
                .proposito(PropositoOtp.PAGO_SERVICIO)
                .operacionId("OP-20261117-001")
                .monto(new BigDecimal("150.00"))
                .build();

        GenerarOtpResponse response = GenerarOtpResponse.builder()
                .desafioId("desafio-test-uuid")
                .proposito("PAGO_SERVICIO")
                .operacionId("OP-20261117-001")
                .expiraEnSegundos(300)
                .maxIntentos(3)
                .codigoSimulado("123456")
                .mensaje("Desafío OTP generado exitosamente")
                .build();

        when(otpService.generarDesafioOtp(any(GenerarOtpRequest.class))).thenReturn(response);

        mockMvc.perform(post("/otp/generar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("200"))
                .andExpect(jsonPath("$.data.desafioId").value("desafio-test-uuid"))
                .andExpect(jsonPath("$.data.codigoSimulado").value("123456"))
                .andExpect(jsonPath("$.data.expiraEnSegundos").value(300));

        verify(otpService).generarDesafioOtp(any(GenerarOtpRequest.class));
    }

    @Test
    @DisplayName("POST /otp/generar - Falla cuando el propósito es nulo (400 Bad Request)")
    void debeRechazarGenerarSinProposito() throws Exception {
        GenerarOtpRequest request = GenerarOtpRequest.builder()
                .proposito(null)
                .build();

        mockMvc.perform(post("/otp/generar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("POST /otp/validar - Exitoso con código de 6 dígitos")
    void debeValidarOtpExitosamente() throws Exception {
        ValidarOtpRequest request = ValidarOtpRequest.builder()
                .desafioId("desafio-test-uuid")
                .codigo("123456")
                .operacionId("OP-20261117-001")
                .build();

        ValidarOtpResponse response = ValidarOtpResponse.builder()
                .desafioId("desafio-test-uuid")
                .valido(true)
                .proposito("PAGO_SERVICIO")
                .operacionId("OP-20261117-001")
                .authorizationToken("auth-token-xyz")
                .mensaje("Código OTP validado y consumido exitosamente")
                .build();

        when(otpService.validarDesafioOtp(any(ValidarOtpRequest.class))).thenReturn(response);

        mockMvc.perform(post("/otp/validar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("200"))
                .andExpect(jsonPath("$.data.valido").value(true))
                .andExpect(jsonPath("$.data.authorizationToken").value("auth-token-xyz"));

        verify(otpService).validarDesafioOtp(any(ValidarOtpRequest.class));
    }

    @Test
    @DisplayName("POST /otp/validar - Falla cuando el código no tiene 6 dígitos (400 Bad Request)")
    void debeRechazarCodigoInvalidoFormato() throws Exception {
        ValidarOtpRequest request = ValidarOtpRequest.builder()
                .desafioId("desafio-test-uuid")
                .codigo("12345") // 5 dígitos
                .build();

        mockMvc.perform(post("/otp/validar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }
}

