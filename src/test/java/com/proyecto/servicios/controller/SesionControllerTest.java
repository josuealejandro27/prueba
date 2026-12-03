package com.proyecto.servicios.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.proyecto.servicios.enums.EstadoSesion;
import com.proyecto.servicios.exception.GlobalExceptionHandler;
import com.proyecto.servicios.model.sesion.CerrarSesionRequest;
import com.proyecto.servicios.model.sesion.SesionResponse;
import com.proyecto.servicios.service.SesionService;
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

import java.time.LocalDateTime;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class SesionControllerTest {

    @Mock
    private SesionService sesionService;

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());

        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();

        mockMvc = MockMvcBuilders
                .standaloneSetup(new SesionController(sesionService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setValidator(validator)
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .build();
    }

    @Test
    @DisplayName("POST /sesiones/activa debe retornar la sesión activa del usuario autenticado")
    void testObtenerSesionActiva_Exito() throws Exception {
        SesionResponse mockResponse = SesionResponse.builder()
                .sessionId("session-123")
                .usuarioId(10L)
                .correo("test@empresa.com")
                .plataforma("FLUTTER_ANDROID")
                .deviceInfo("Pixel 7")
                .ipOrigen("192.168.1.100")
                .estado(EstadoSesion.ACTIVA)
                .fechaCreacion(LocalDateTime.now())
                .fechaExpiracion(LocalDateTime.now().plusHours(1))
                .ultimaActividad(LocalDateTime.now())
                .build();

        when(sesionService.obtenerSesionActiva()).thenReturn(mockResponse);

        mockMvc.perform(post("/sesiones/activa")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("200"))
                .andExpect(jsonPath("$.data.sessionId").value("session-123"))
                .andExpect(jsonPath("$.data.correo").value("test@empresa.com"))
                .andExpect(jsonPath("$.data.estado").value("ACTIVA"));

        verify(sesionService).obtenerSesionActiva();
    }

    @Test
    @DisplayName("POST /sesiones/cerrar debe cerrar la sesión actual voluntariamente")
    void testCerrarSesionActual_Exito() throws Exception {
        SesionResponse mockResponse = SesionResponse.builder()
                .sessionId("session-123")
                .usuarioId(10L)
                .correo("test@empresa.com")
                .estado(EstadoSesion.CERRADA_MANUAL)
                .fechaCierre(LocalDateTime.now())
                .build();

        when(sesionService.cerrarSesionActual()).thenReturn(mockResponse);

        mockMvc.perform(post("/sesiones/cerrar")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("200"))
                .andExpect(jsonPath("$.data.sessionId").value("session-123"))
                .andExpect(jsonPath("$.data.estado").value("CERRADA_MANUAL"));

        verify(sesionService).cerrarSesionActual();
    }

    @Test
    @DisplayName("POST /sesiones/cerrar-remota debe cerrar sesión remota con sessionId")
    void testCerrarSesionRemota_Exito() throws Exception {
        CerrarSesionRequest request = CerrarSesionRequest.builder()
                .sessionId("session-remota-456")
                .motivo("Cierre forzado desde web")
                .build();

        SesionResponse mockResponse = SesionResponse.builder()
                .sessionId("session-remota-456")
                .usuarioId(10L)
                .correo("test@empresa.com")
                .estado(EstadoSesion.CERRADA_REMOTA)
                .fechaCierre(LocalDateTime.now())
                .build();

        when(sesionService.cerrarSesionRemota(any(CerrarSesionRequest.class))).thenReturn(mockResponse);

        mockMvc.perform(post("/sesiones/cerrar-remota")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("200"))
                .andExpect(jsonPath("$.data.sessionId").value("session-remota-456"))
                .andExpect(jsonPath("$.data.estado").value("CERRADA_REMOTA"));

        verify(sesionService).cerrarSesionRemota(any(CerrarSesionRequest.class));
    }
}

