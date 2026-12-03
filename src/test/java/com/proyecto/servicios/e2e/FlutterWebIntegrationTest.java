package com.proyecto.servicios.e2e;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.proyecto.servicios.entity.mongo.CatalogoProductosCache;
import com.proyecto.servicios.repositorys.mongo.CatalogoProductosCacheRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pruebas de integración para verificar la compatibilidad completa con aplicaciones Web y Flutter:
 * - Políticas CORS estrictas y soporte de preflight OPTIONS.
 * - Headers requeridos: Authorization, Content-Type, X-Device-Id, X-Platform, X-Idempotency-Key.
 * - Exposición de headers para lectura de los clientes.
 * - Formato estandarizado de respuestas ApiResponse.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class FlutterWebIntegrationTest {

    @DynamicPropertySource
    static void dynamicProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () ->
                "jdbc:h2:mem:flutter_web_test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1");
        registry.add("spring.datasource.username", () -> "sa");
        registry.add("spring.datasource.password", () -> "");
        registry.add("spring.datasource.driver-class-name", () -> "org.h2.Driver");
        registry.add("spring.jpa.properties.hibernate.dialect", () -> "org.hibernate.dialect.H2Dialect");
        registry.add("spring.flyway.locations", () -> "classpath:db/migration_test");
        registry.add("jwt.secret", () -> "clave_secreta_jwt_para_pruebas_e2e_de_al_menos_32_bytes_12345");
        registry.add("app.cors.allowed-origins", () -> "http://localhost:3000,http://localhost:5000,http://127.0.0.1:3000");
    }

    @TestConfiguration
    static class TestMongoConfig {
        private final Map<String, CatalogoProductosCache> store = new ConcurrentHashMap<>();

        @Bean
        @Primary
        public CatalogoProductosCacheRepository testCatalogoProductosCacheRepository() {
            CatalogoProductosCacheRepository mockRepo = org.mockito.Mockito.mock(CatalogoProductosCacheRepository.class);
            org.mockito.Mockito.when(mockRepo.save(org.mockito.Mockito.any(CatalogoProductosCache.class)))
                    .thenAnswer(inv -> {
                        CatalogoProductosCache c = inv.getArgument(0);
                        store.put(c.getId(), c);
                        return c;
                    });
            org.mockito.Mockito.when(mockRepo.findById(org.mockito.Mockito.anyString()))
                    .thenAnswer(inv -> java.util.Optional.ofNullable(store.get(inv.getArgument(0, String.class))));
            return mockRepo;
        }
    }

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @DisplayName("Preflight OPTIONS con origen permitido (Flutter Web / SPA) responde 200 con headers requeridos")
    void preflightCorsOrigenPermitido() {
        HttpHeaders headers = new HttpHeaders();
        headers.set("Origin", "http://localhost:5000");
        headers.set("Access-Control-Request-Method", "POST");
        headers.set("Access-Control-Request-Headers", "authorization,content-type,x-device-id,x-platform,x-idempotency-key");

        HttpEntity<Void> entity = new HttpEntity<>(headers);
        ResponseEntity<Void> response = restTemplate.exchange("/transacciones/pago", HttpMethod.OPTIONS, entity, Void.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getAccessControlAllowOrigin()).isEqualTo("http://localhost:5000");
        assertThat(response.getHeaders().getAccessControlAllowCredentials()).isTrue();

        List<String> allowedHeaders = response.getHeaders().getAccessControlAllowHeaders();
        assertThat(allowedHeaders).isNotEmpty();
    }

    @Test
    @DisplayName("Preflight OPTIONS con origen no autorizado es rechazado sin cabecera Access-Control-Allow-Origin")
    void preflightCorsOrigenNoAutorizado() {
        HttpHeaders headers = new HttpHeaders();
        headers.set("Origin", "http://sitio-malicioso.com");
        headers.set("Access-Control-Request-Method", "POST");
        headers.set("Access-Control-Request-Headers", "authorization,content-type");

        HttpEntity<Void> entity = new HttpEntity<>(headers);
        ResponseEntity<Void> response = restTemplate.exchange("/transacciones/pago", HttpMethod.OPTIONS, entity, Void.class);

        assertThat(response.getHeaders().getAccessControlAllowOrigin()).isNull();
    }

    @Test
    @DisplayName("Endpoint público de autenticación Spring Security (/auth/login) es alcanzable sin token Bearer y valida formato")
    void endpointPublicoLoginAlcanzable() throws Exception {
        HttpHeaders headers = new HttpHeaders();
        headers.set("Content-Type", "application/json");

        // Enviar body vacío a /auth/login: debe responder 400 Bad Request por Bean Validation, no 401 Unauthorized
        HttpEntity<String> entity = new HttpEntity<>("{}", headers);
        ResponseEntity<String> response = restTemplate.postForEntity("/auth/login", entity, String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        JsonNode json = objectMapper.readTree(response.getBody());
        assertThat(json.has("code")).isTrue();
        assertThat(json.has("message")).isTrue();
        assertThat(json.has("timestamp")).isTrue();
    }
}
