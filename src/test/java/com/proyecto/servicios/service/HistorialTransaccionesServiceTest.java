package com.proyecto.servicios.service;

import com.proyecto.servicios.entity.clientes.CuentaBancaria;
import com.proyecto.servicios.entity.clientes.PersonaFisica;
import com.proyecto.servicios.entity.clientes.Usuario;
import com.proyecto.servicios.entity.transacciones.TransaccionFinanciera;
import com.proyecto.servicios.enums.EstadoTransaccion;
import com.proyecto.servicios.enums.TipoOperacion;
import com.proyecto.servicios.exception.UsuarioException;
import com.proyecto.servicios.model.historial.ConsultarHistorialRequest;
import com.proyecto.servicios.model.historial.DetalleHistorialRequest;
import com.proyecto.servicios.model.historial.HistorialPaginadoResponse;
import com.proyecto.servicios.model.historial.TransaccionHistorialDTO;
import com.proyecto.servicios.repositorys.clientes.CuentaBancariaRepository;
import com.proyecto.servicios.repositorys.clientes.UsuarioRepository;
import com.proyecto.servicios.repositorys.mongo.CatalogoProductosCacheRepository;
import com.proyecto.servicios.repositorys.transacciones.TransaccionFinancieraRepository;
import com.proyecto.servicios.service.Impl.HistorialTransaccionesServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HistorialTransaccionesServiceTest {

    @Mock
    private UsuarioRepository usuarioRepository;

    @Mock
    private CuentaBancariaRepository cuentaRepository;

    @Mock
    private TransaccionFinancieraRepository transaccionRepository;

    @Mock
    private CatalogoProductosCacheRepository cacheRepository;

    private HistorialTransaccionesServiceImpl historialService;

    private Usuario mockUsuario;
    private PersonaFisica mockCliente;
    private CuentaBancaria mockCuenta;

    @BeforeEach
    void setUp() {
        historialService = new HistorialTransaccionesServiceImpl(
                usuarioRepository,
                cuentaRepository,
                transaccionRepository,
                cacheRepository
        );

        mockCliente = new PersonaFisica();
        mockCliente.setId(10L);
        mockCliente.setCorreo("cliente.test@empresa.com");
        mockCliente.setNombre("Carlos");

        mockUsuario = new Usuario();
        mockUsuario.setId(1L);
        mockUsuario.setCorreo("cliente.test@empresa.com");
        mockUsuario.setCliente(mockCliente);
        mockUsuario.setActivo(true);

        mockCuenta = new CuentaBancaria();
        mockCuenta.setId(100L);
        mockCuenta.setNumeroCuenta("1234567890123456");
        mockCuenta.setPersonaFisica(mockCliente);

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(mockUsuario.getCorreo(), null, Collections.emptyList()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("consultarHistorial devuelve la lista paginada de compras del usuario autenticado")
    void testConsultarHistorial_Exito() {
        when(usuarioRepository.findByCorreoWithCliente(mockUsuario.getCorreo()))
                .thenReturn(Optional.of(mockUsuario));

        when(cuentaRepository.findByPersonaFisicaId(mockCliente.getId()))
                .thenReturn(List.of(mockCuenta));

        TransaccionFinanciera tx = TransaccionFinanciera.builder()
                .id(50L)
                .folio("folio-abc-123")
                .idempotencyKey("idemp-1")
                .cuenta(mockCuenta)
                .monto(new BigDecimal("150.00"))
                .tipoOperacion(TipoOperacion.PAGO_SERVICIO)
                .estado(EstadoTransaccion.EXITOSA)
                .idServicio(105L)
                .idProducto(201L)
                .referencia("5512345678")
                .fechaCreacion(LocalDateTime.now())
                .build();

        Page<TransaccionFinanciera> page = new PageImpl<>(List.of(tx));
        when(transaccionRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(page);

        ConsultarHistorialRequest request = ConsultarHistorialRequest.builder()
                .pagina(0)
                .elementosPorPagina(10)
                .build();

        HistorialPaginadoResponse response = historialService.consultarHistorial(request);

        assertThat(response).isNotNull();
        assertThat(response.getTotalElementos()).isEqualTo(1L);
        assertThat(response.getTransacciones()).hasSize(1);
        TransaccionHistorialDTO dto = response.getTransacciones().get(0);
        assertThat(dto.getFolio()).isEqualTo("folio-abc-123");
        assertThat(dto.getMonto()).isEqualByComparingTo("150.00");
        assertThat(dto.getNumeroCuenta()).isEqualTo("1234567890123456");
        assertThat(dto.getLogoUrl()).contains("105.png");
    }

    @Test
    @DisplayName("consultarHistorial con cuenta ajena lanza UsuarioException 403 (Anti-IDOR)")
    void testConsultarHistorial_AntiIdor_CuentaAjena_LanzaExcepcion() {
        when(usuarioRepository.findByCorreoWithCliente(mockUsuario.getCorreo()))
                .thenReturn(Optional.of(mockUsuario));

        when(cuentaRepository.findByPersonaFisicaId(mockCliente.getId()))
                .thenReturn(List.of(mockCuenta)); // Solo posee la cuenta 1234567890123456

        ConsultarHistorialRequest request = ConsultarHistorialRequest.builder()
                .numeroCuenta("9999999999999999") // Cuenta ajena
                .build();

        assertThatThrownBy(() -> historialService.consultarHistorial(request))
                .isInstanceOf(UsuarioException.class)
                .satisfies(ex -> {
                    UsuarioException ue = (UsuarioException) ex;
                    assertThat(ue.getCode()).isEqualTo("ACCESO_DENEGADO");
                    assertThat(ue.getHttpStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                });
    }

    @Test
    @DisplayName("consultarDetalle retorna el detalle completo de la compra propia")
    void testConsultarDetalle_Exito() {
        when(usuarioRepository.findByCorreoWithCliente(mockUsuario.getCorreo()))
                .thenReturn(Optional.of(mockUsuario));

        TransaccionFinanciera tx = TransaccionFinanciera.builder()
                .id(50L)
                .folio("folio-propio-123")
                .idempotencyKey("idemp-2")
                .cuenta(mockCuenta)
                .monto(new BigDecimal("99.90"))
                .tipoOperacion(TipoOperacion.PAGO_SERVICIO)
                .estado(EstadoTransaccion.EXITOSA)
                .idServicio(105L)
                .idProducto(201L)
                .referencia("5587654321")
                .fechaCreacion(LocalDateTime.now())
                .build();

        when(transaccionRepository.findByFolio("folio-propio-123"))
                .thenReturn(Optional.of(tx));

        DetalleHistorialRequest request = DetalleHistorialRequest.builder()
                .folio("folio-propio-123")
                .build();

        TransaccionHistorialDTO response = historialService.consultarDetalle(request);

        assertThat(response).isNotNull();
        assertThat(response.getFolio()).isEqualTo("folio-propio-123");
        assertThat(response.getMonto()).isEqualByComparingTo("99.90");
        assertThat(response.getNumeroCuenta()).isEqualTo("1234567890123456");
    }

    @Test
    @DisplayName("consultarDetalle sobre una transacción de otro usuario lanza UsuarioException 403 (Anti-IDOR)")
    void testConsultarDetalle_AntiIdor_TransaccionAjena_LanzaExcepcion() {
        when(usuarioRepository.findByCorreoWithCliente(mockUsuario.getCorreo()))
                .thenReturn(Optional.of(mockUsuario));

        PersonaFisica otroCliente = new PersonaFisica();
        otroCliente.setId(999L); // ID de cliente distinto

        CuentaBancaria cuentaAjena = new CuentaBancaria();
        cuentaAjena.setId(999L);
        cuentaAjena.setNumeroCuenta("9999999999999999");
        cuentaAjena.setPersonaFisica(otroCliente);

        TransaccionFinanciera txAjena = TransaccionFinanciera.builder()
                .id(88L)
                .folio("folio-ajeno-456")
                .cuenta(cuentaAjena)
                .build();

        when(transaccionRepository.findByFolio("folio-ajeno-456"))
                .thenReturn(Optional.of(txAjena));

        DetalleHistorialRequest request = DetalleHistorialRequest.builder()
                .folio("folio-ajeno-456")
                .build();

        assertThatThrownBy(() -> historialService.consultarDetalle(request))
                .isInstanceOf(UsuarioException.class)
                .satisfies(ex -> {
                    UsuarioException ue = (UsuarioException) ex;
                    assertThat(ue.getCode()).isEqualTo("ACCESO_DENEGADO");
                    assertThat(ue.getHttpStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                });
    }

    @Test
    @DisplayName("consultarDetalle de transacción RECHAZADA con código -1 incluye todos los campos de recibo y UPC de 10 dígitos")
    void testConsultarDetalle_RechazoMenosUno_DevuelveFormatoReciboCompleto() {
        when(usuarioRepository.findByCorreoWithCliente(mockUsuario.getCorreo()))
                .thenReturn(Optional.of(mockUsuario));

        LocalDateTime fechaEnvio = LocalDateTime.of(2026, 11, 24, 19, 33, 58);
        LocalDateTime fechaResolucion = LocalDateTime.of(2026, 11, 25, 1, 33, 0);

        TransaccionFinanciera txRechazada = TransaccionFinanciera.builder()
                .id(77L)
                .folio("d2199133-5b22-4695-8d36-fcba42f044be")
                .idempotencyKey("idemp-rechazo-recibo")
                .cuenta(mockCuenta)
                .monto(new BigDecimal("200.00"))
                .tipoOperacion(TipoOperacion.PAGO_SERVICIO)
                .estado(EstadoTransaccion.RECHAZADA)
                .idServicio(2284L)
                .idProducto(14303L)
                .referencia("1111111111")
                .upc("K7M2P9X4Q8")
                .codigoRespuestaProveedor("-1")
                .mensajeProveedor("Servicio no disponible a causa de origen no válido")
                .fechaEnvio(fechaEnvio)
                .fechaCreacion(fechaEnvio)
                .fechaActualizacion(fechaResolucion)
                .build();

        when(transaccionRepository.findByFolio("d2199133-5b22-4695-8d36-fcba42f044be"))
                .thenReturn(Optional.of(txRechazada));

        DetalleHistorialRequest request = DetalleHistorialRequest.builder()
                .folio("d2199133-5b22-4695-8d36-fcba42f044be")
                .build();

        TransaccionHistorialDTO recibo = historialService.consultarDetalle(request);

        assertThat(recibo.getTituloRecibo()).isEqualTo("PAGO RECHAZADO");
        assertThat(recibo.getMonto()).isEqualByComparingTo("200.00");
        assertThat(recibo.getMoneda()).isEqualTo("MXN");
        assertThat(recibo.getCuentaCargoEnmascarada()).isEqualTo("************3456");
        assertThat(recibo.getUpc()).isEqualTo("K7M2P9X4Q8").matches("^(?=.*[A-Za-z])[A-Za-z0-9]{10}$");
        assertThat(recibo.getAutorizacion()).isEqualTo("-1");
        assertThat(recibo.getFechaEnvio()).isEqualTo(fechaEnvio);
        assertThat(recibo.getFecha()).isEqualTo(fechaResolucion);
        assertThat(recibo.getEstado()).isEqualTo(EstadoTransaccion.RECHAZADA);
        assertThat(recibo.getRespuestaProveedor()).isEqualTo("Servicio no disponible a causa de origen no válido");
    }
}
