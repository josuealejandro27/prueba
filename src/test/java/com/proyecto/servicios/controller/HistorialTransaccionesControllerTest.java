package com.proyecto.servicios.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.proyecto.servicios.enums.EstadoTransaccion;
import com.proyecto.servicios.enums.TipoOperacion;
import com.proyecto.servicios.exception.GlobalExceptionHandler;
import com.proyecto.servicios.model.historial.ConsultarHistorialRequest;
import com.proyecto.servicios.model.historial.DetalleHistorialRequest;
import com.proyecto.servicios.model.historial.HistorialPaginadoResponse;
import com.proyecto.servicios.model.historial.TransaccionHistorialDTO;
import com.proyecto.servicios.service.HistorialTransaccionesService;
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
import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class HistorialTransaccionesControllerTest {

    @Mock
    private HistorialTransaccionesService historialService;

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());

        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();

        mockMvc = MockMvcBuilders
                .standaloneSetup(new HistorialTransaccionesController(historialService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setValidator(validator)
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .build();
    }

    @Test
    @DisplayName("POST /historial/consultar debe retornar lista paginada de transacciones")
    void testConsultarHistorial_Exito() throws Exception {
        TransaccionHistorialDTO txDto = TransaccionHistorialDTO.builder()
                .folio("folio-abc-123")
                .numeroCuenta("1234567890123456")
                .monto(new BigDecimal("100.00"))
                .tipoOperacion(TipoOperacion.PAGO_SERVICIO)
                .estado(EstadoTransaccion.EXITOSA)
                .idServicio(105L)
                .nombreServicio("Telcel")
                .idProducto(201L)
                .nombreProducto("Paquete 100")
                .logoUrl("https://gestopago.portalventas.net/sistema/images/gestopago/servicios/105.png")
                .referencia("5512345678")
                .fechaCreacion(LocalDateTime.now())
                .build();

        HistorialPaginadoResponse mockResponse = HistorialPaginadoResponse.builder()
                .paginaActual(0)
                .totalPaginas(1)
                .totalElementos(1L)
                .elementosPorPagina(10)
                .transacciones(List.of(txDto))
                .build();

        when(historialService.consultarHistorial(any(ConsultarHistorialRequest.class)))
                .thenReturn(mockResponse);

        ConsultarHistorialRequest request = ConsultarHistorialRequest.builder()
                .pagina(0)
                .elementosPorPagina(10)
                .build();

        mockMvc.perform(post("/historial/consultar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("200"))
                .andExpect(jsonPath("$.data.totalElementos").value(1))
                .andExpect(jsonPath("$.data.transacciones[0].folio").value("folio-abc-123"))
                .andExpect(jsonPath("$.data.transacciones[0].nombreServicio").value("Telcel"))
                .andExpect(jsonPath("$.data.transacciones[0].logoUrl")
                        .value("https://gestopago.portalventas.net/sistema/images/gestopago/servicios/105.png"));

        verify(historialService).consultarHistorial(any(ConsultarHistorialRequest.class));
    }

    @Test
    @DisplayName("POST /historial/detalle debe retornar el detalle de la transacción por folio")
    void testConsultarDetalle_Exito() throws Exception {
        TransaccionHistorialDTO mockResponse = TransaccionHistorialDTO.builder()
                .folio("folio-abc-123")
                .numeroCuenta("1234567890123456")
                .monto(new BigDecimal("100.00"))
                .tipoOperacion(TipoOperacion.PAGO_SERVICIO)
                .estado(EstadoTransaccion.EXITOSA)
                .idServicio(105L)
                .nombreServicio("Telcel")
                .idProducto(201L)
                .nombreProducto("Paquete 100")
                .referencia("5512345678")
                .folioProveedor("GP-123456")
                .fechaCreacion(LocalDateTime.now())
                .build();

        when(historialService.consultarDetalle(any(DetalleHistorialRequest.class)))
                .thenReturn(mockResponse);

        DetalleHistorialRequest request = DetalleHistorialRequest.builder()
                .folio("folio-abc-123")
                .build();

        mockMvc.perform(post("/historial/detalle")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("200"))
                .andExpect(jsonPath("$.data.folio").value("folio-abc-123"))
                .andExpect(jsonPath("$.data.folioProveedor").value("GP-123456"))
                .andExpect(jsonPath("$.data.estado").value("EXITOSA"));

        verify(historialService).consultarDetalle(any(DetalleHistorialRequest.class));
    }
}
