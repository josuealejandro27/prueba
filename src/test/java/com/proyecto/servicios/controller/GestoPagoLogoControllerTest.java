package com.proyecto.servicios.controller;

import com.proyecto.servicios.service.GestoPagoTokenService;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.util.Optional;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas del controlador GestoPagoLogoController")
class GestoPagoLogoControllerTest {

    private static final byte[] PNG_MOCK_BYTES = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
    private static final byte[] JPG_MOCK_BYTES = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0};

    private static HttpServer server;
    private static int puertoMock;

    @Mock
    private GestoPagoTokenService tokenService;

    private MockMvc mockMvc;

    @BeforeAll
    static void iniciarMockHttp() throws IOException {
        server = HttpServer.create(new InetSocketAddress(0), 0);
        puertoMock = server.getAddress().getPort();

        server.createContext("/sistema/images/gestopago/servicios/2284.png", exchange -> {
            exchange.getResponseHeaders().set("Content-Type", "image/png");
            exchange.sendResponseHeaders(200, PNG_MOCK_BYTES.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(PNG_MOCK_BYTES);
            }
        });

        server.createContext("/sistema/images/gestopago/referencias/79.jpg", exchange -> {
            exchange.getResponseHeaders().set("Content-Type", "image/jpeg");
            exchange.sendResponseHeaders(200, JPG_MOCK_BYTES.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(JPG_MOCK_BYTES);
            }
        });

        server.createContext("/sistema/images/gestopago/servicios/999999.png", exchange -> {
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
        });

        server.start();
    }

    @AfterAll
    static void apagarMockHttp() {
        if (server != null) {
            server.stop(0);
        }
    }

    @BeforeEach
    void setUp() {
        String baseUrlLogos = "http://localhost:" + puertoMock + "/sistema/images/gestopago/servicios/";
        String baseUrlRefs = "http://localhost:" + puertoMock + "/sistema/images/gestopago/referencias/";
        GestoPagoLogoController controller = new GestoPagoLogoController(tokenService, baseUrlLogos, baseUrlRefs);
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    @DisplayName("GET /gestopago/logo/{idServicio} devuelve 200 OK con bytes PNG y Cache-Control")
    void obtenerLogoServicio_Exitoso_DevuelvePng() throws Exception {
        when(tokenService.obtenerTokenVigente()).thenReturn(Optional.of("token-mock-123"));

        mockMvc.perform(get("/gestopago/logo/2284"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(header().string("Cache-Control", "max-age=86400, public"))
                .andExpect(content().bytes(PNG_MOCK_BYTES));
    }

    @Test
    @DisplayName("GET /gestopago/referencia/{idServicio} devuelve 200 OK con bytes JPG")
    void obtenerImagenReferencia_Exitoso_DevuelveJpg() throws Exception {
        when(tokenService.obtenerTokenVigente()).thenReturn(Optional.empty());

        mockMvc.perform(get("/gestopago/referencia/79"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_JPEG))
                .andExpect(content().bytes(JPG_MOCK_BYTES));
    }

    @Test
    @DisplayName("GET /gestopago/logo/{idServicio} con idServicio <= 0 devuelve 400 Bad Request")
    void obtenerLogoServicio_IdInvalido_Devuelve400() throws Exception {
        mockMvc.perform(get("/gestopago/logo/0"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("GET /gestopago/logo/{idServicio} inexistente en GestoPago devuelve 404 Not Found")
    void obtenerLogoServicio_Inexistente_Devuelve404() throws Exception {
        when(tokenService.obtenerTokenVigente()).thenReturn(Optional.empty());

        mockMvc.perform(get("/gestopago/logo/999999"))
                .andExpect(status().isNotFound());
    }
}
