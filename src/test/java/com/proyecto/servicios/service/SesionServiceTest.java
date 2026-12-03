package com.proyecto.servicios.service;

import com.proyecto.servicios.entity.clientes.Usuario;
import com.proyecto.servicios.entity.seguridad.SesionActiva;
import com.proyecto.servicios.enums.EstadoSesion;
import com.proyecto.servicios.model.sesion.CerrarSesionRequest;
import com.proyecto.servicios.model.sesion.SesionResponse;
import com.proyecto.servicios.repositorys.clientes.UsuarioRepository;
import com.proyecto.servicios.repositorys.seguridad.SesionActivaRepository;
import com.proyecto.servicios.service.Impl.SesionServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SesionServiceTest {

    @Mock
    private SesionActivaRepository sesionActivaRepository;

    @Mock
    private UsuarioRepository usuarioRepository;

    private SesionServiceImpl sesionService;

    private Usuario mockUsuario;

    @BeforeEach
    void setUp() {
        sesionService = new SesionServiceImpl(
                sesionActivaRepository,
                usuarioRepository,
                86400000L, // 24 horas
                1800L      // 30 minutos de inactividad
        );

        mockUsuario = new Usuario();
        mockUsuario.setId(1L);
        mockUsuario.setCorreo("usuario.test@empresa.com");
        mockUsuario.setActivo(true);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("registrarNuevaSesion debe cerrar sesiones activas previas y registrar una nueva activa")
    void testRegistrarNuevaSesion_CierraSesionPreviaYRegistraNueva() {
        SesionActiva sesionPrevia = SesionActiva.builder()
                .sessionId("old-session-id")
                .usuario(mockUsuario)
                .estado(EstadoSesion.ACTIVA)
                .plataforma("WEB")
                .build();

        when(sesionActivaRepository.findAllByUsuarioIdAndEstado(eq(1L), eq(EstadoSesion.ACTIVA)))
                .thenReturn(List.of(sesionPrevia));

        when(sesionActivaRepository.save(any(SesionActiva.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        SesionActiva resultado = sesionService.registrarNuevaSesion(
                mockUsuario, "raw-jwt-token-12345", "FLUTTER_ANDROID", "Pixel 7 Pro", "192.168.1.50");

        assertNotNull(resultado);
        assertEquals(EstadoSesion.ACTIVA, resultado.getEstado());
        assertEquals("FLUTTER_ANDROID", resultado.getPlataforma());
        assertEquals("Pixel 7 Pro", resultado.getDeviceInfo());
        assertEquals("192.168.1.50", resultado.getIpOrigen());
        assertNotNull(resultado.getSessionTokenHash());

        // Verificar que la sesión previa fue cambiada a CERRADA_REMOTA
        assertEquals(EstadoSesion.CERRADA_REMOTA, sesionPrevia.getEstado());
        verify(sesionActivaRepository, atLeastOnce()).save(sesionPrevia);
    }

    @Test
    @DisplayName("esSesionActivaValida retorna true cuando la sesión existe, está ACTIVA y no está expirada")
    void testEsSesionActivaValida_ValidaYNoExpirada_RetornaTrue() {
        String token = "sample-token-abc";
        LocalDateTime ahora = LocalDateTime.now();

        SesionActiva sesion = SesionActiva.builder()
                .sessionId("sess-1")
                .usuario(mockUsuario)
                .estado(EstadoSesion.ACTIVA)
                .fechaExpiracion(ahora.plusHours(2))
                .ultimaActividad(ahora.minusMinutes(5))
                .build();

        when(sesionActivaRepository.findBySessionTokenHash(any(String.class)))
                .thenReturn(Optional.of(sesion));

        boolean valida = sesionService.esSesionActivaValida(token);

        assertTrue(valida);
    }

    @Test
    @DisplayName("esSesionActivaValida retorna false si la sesión no existe en base de datos")
    void testEsSesionActivaValida_NoExiste_RetornaFalse() {
        when(sesionActivaRepository.findBySessionTokenHash(any(String.class)))
                .thenReturn(Optional.empty());

        boolean valida = sesionService.esSesionActivaValida("unknown-token");

        assertFalse(valida);
    }

    @Test
    @DisplayName("esSesionActivaValida retorna false si la sesión está en estado CERRADA_REMOTA")
    void testEsSesionActivaValida_CerradaRemota_RetornaFalse() {
        SesionActiva sesion = SesionActiva.builder()
                .sessionId("sess-cerrada")
                .usuario(mockUsuario)
                .estado(EstadoSesion.CERRADA_REMOTA)
                .fechaExpiracion(LocalDateTime.now().plusHours(2))
                .build();

        when(sesionActivaRepository.findBySessionTokenHash(any(String.class)))
                .thenReturn(Optional.of(sesion));

        boolean valida = sesionService.esSesionActivaValida("token-cerrado");

        assertFalse(valida);
    }

    @Test
    @DisplayName("esSesionActivaValida detecta inactividad mayor a 30 minutos, la marca EXPIRADA y retorna false")
    void testEsSesionActivaValida_ExpiradaPorInactividad() {
        LocalDateTime ahora = LocalDateTime.now();
        SesionActiva sesion = SesionActiva.builder()
                .sessionId("sess-inactiva")
                .usuario(mockUsuario)
                .estado(EstadoSesion.ACTIVA)
                .fechaExpiracion(ahora.plusHours(2))
                .ultimaActividad(ahora.minusMinutes(35)) // Inactivo hace 35 min (> 30 min)
                .build();

        when(sesionActivaRepository.findBySessionTokenHash(any(String.class)))
                .thenReturn(Optional.of(sesion));

        boolean valida = sesionService.esSesionActivaValida("token-inactivo");

        assertFalse(valida);
        assertEquals(EstadoSesion.EXPIRADA, sesion.getEstado());
        verify(sesionActivaRepository).save(sesion);
    }

    @Test
    @DisplayName("cerrarSesionActual invalida voluntariamente la sesión del usuario autenticado")
    void testCerrarSesionActual_Exito() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(mockUsuario.getCorreo(), null, Collections.emptyList()));

        when(usuarioRepository.findByCorreo(mockUsuario.getCorreo()))
                .thenReturn(Optional.of(mockUsuario));

        SesionActiva sesionActiva = SesionActiva.builder()
                .sessionId("sess-activa-actual")
                .usuario(mockUsuario)
                .estado(EstadoSesion.ACTIVA)
                .build();

        when(sesionActivaRepository.findByUsuarioIdAndEstado(1L, EstadoSesion.ACTIVA))
                .thenReturn(Optional.of(sesionActiva));

        when(sesionActivaRepository.save(any(SesionActiva.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        SesionResponse respuesta = sesionService.cerrarSesionActual();

        assertNotNull(respuesta);
        assertEquals(EstadoSesion.CERRADA_MANUAL, respuesta.getEstado());
        assertEquals("sess-activa-actual", respuesta.getSessionId());
    }

    @Test
    @DisplayName("cerrarSesionRemota cierra de manera remota una sesión indicada por sessionId")
    void testCerrarSesionRemota_Exito() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(mockUsuario.getCorreo(), null, Collections.emptyList()));

        when(usuarioRepository.findByCorreo(mockUsuario.getCorreo()))
                .thenReturn(Optional.of(mockUsuario));

        SesionActiva sesionRemota = SesionActiva.builder()
                .sessionId("sess-otra-plataforma")
                .usuario(mockUsuario)
                .estado(EstadoSesion.ACTIVA)
                .plataforma("FLUTTER_IOS")
                .build();

        when(sesionActivaRepository.findBySessionId("sess-otra-plataforma"))
                .thenReturn(Optional.of(sesionRemota));

        when(sesionActivaRepository.save(any(SesionActiva.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        CerrarSesionRequest request = CerrarSesionRequest.builder()
                .sessionId("sess-otra-plataforma")
                .motivo("Dispositivo perdido")
                .build();

        SesionResponse respuesta = sesionService.cerrarSesionRemota(request);

        assertNotNull(respuesta);
        assertEquals(EstadoSesion.CERRADA_REMOTA, respuesta.getEstado());
    }

    @Test
    @DisplayName("registrarActividad actualiza la marca de tiempo de última actividad")
    void testRegistrarActividad_ActualizaFecha() {
        LocalDateTime pasada = LocalDateTime.now().minusMinutes(5);
        SesionActiva sesion = SesionActiva.builder()
                .sessionId("sess-act")
                .usuario(mockUsuario)
                .estado(EstadoSesion.ACTIVA)
                .ultimaActividad(pasada)
                .build();

        when(sesionActivaRepository.findBySessionTokenHash(any(String.class)))
                .thenReturn(Optional.of(sesion));

        sesionService.registrarActividad("raw-token-activo");

        assertTrue(sesion.getUltimaActividad().isAfter(pasada));
        verify(sesionActivaRepository).save(sesion);
    }
}

