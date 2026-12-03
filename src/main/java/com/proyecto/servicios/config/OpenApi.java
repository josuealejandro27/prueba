package com.proyecto.servicios.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;


@Configuration
public class OpenApi {

    private static final String RENDER_URL_DEFAULT = "https://prueba-gestopago.onrender.com";
    private static final String BEARER_AUTH = "BearerAuth";

    /**
     * URL pública del despliegue. En Render se resuelve sola desde
     * RENDER_EXTERNAL_URL; si está vacía se asume entorno local.
     */
    @Value("${app.openapi.server-url:${RENDER_EXTERNAL_URL:}}")
    private String deployedUrl;

    /** URL local de desarrollo. */
    @Value("${app.openapi.local-url:http://localhost:8080}")
    private String localUrl;

    @Bean
    public OpenAPI customOpenAPI() {
        OpenAPI openAPI = new OpenAPI()
                .info(new Info()
                        .title("Plataforma de Comercio Digital y Sistema Bancario Core - API REST")
                        .version("3.0.0")
                        .description("API REST empresarial para Comercio Digital con Spring Security y JWT (identificador central clienteId), Doble Autenticación (2FA) mediante Google Authenticator (TOTP) y Correo Exclusivo Brevo, Sesiones Únicas Centralizadas para Web y Flutter, Catálogo en Caché MongoDB (catalogo_productos_cache), Historial de Compras y Rechazos con Anti-IDOR y Procesamiento de Pagos con Gesto Pago.")
                        .contact(new Contact()
                                .name("Equipo de Arquitectura e Ingeniería de Software")
                                .email("soporte@banco.com"))
                        .license(new License().name("Apache 2.0").url("https://springdoc.org")))
                .components(new Components()
                        .addSecuritySchemes(BEARER_AUTH, new SecurityScheme()
                                .name(BEARER_AUTH)
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Ingrese su token JWT obtenido mediante Spring Security en POST /auth/login")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_AUTH));

        boolean deployed = deployedUrl != null && !deployedUrl.isBlank();
        String publicUrl = deployed ? deployedUrl : RENDER_URL_DEFAULT;

        List<Server> servers = new ArrayList<>();
        if (deployed) {
            // Producción (Render): el público primero
            servers.add(new Server().url(publicUrl).description("Servidor Render"));
            servers.add(new Server().url(localUrl).description("Servidor Local de Desarrollo"));
        } else {
            // Desarrollo local: localhost primero
            servers.add(new Server().url(localUrl).description("Servidor Local de Desarrollo"));
            servers.add(new Server().url(publicUrl).description("Servidor Render"));
        }
        openAPI.setServers(servers);
        return openAPI;
    }
}
