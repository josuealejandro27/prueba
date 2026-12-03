package com.proyecto.servicios.controller;

import com.proyecto.servicios.service.GestoPagoTokenService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * Proxy de imágenes oficiales de GestoPago ({@code getServiceLogo} y {@code getReferenceImage}).
 * Permite resolver rutas como {@code /gestopago/logo/{idServicio}} almacenadas en MongoDB
 * entregando directamente los bytes de la imagen con caché HTTP pública y cabeceras CORS.
 */
@Tag(name = "Imágenes GestoPago", description = "Resolución de logotipos de servicios e imágenes de ayuda de GestoPago")
@RestController
@RequestMapping("/gestopago")
@Slf4j
public class GestoPagoLogoController {

    private static final String HEADER_AUTHORIZATION = "Authorization";

    private final GestoPagoTokenService tokenService;
    private final String logoBaseUrl;
    private final String referenciaBaseUrl;
    private final HttpClient httpClient;

    @Autowired
    public GestoPagoLogoController(
            @Autowired(required = false) GestoPagoTokenService tokenService,
            @Value("${gestopago.imagenes.logo-base-url:https://gestopago.portalventas.net/sistema/images/gestopago/servicios/}") String logoBaseUrl,
            @Value("${gestopago.imagenes.referencia-base-url:https://gestopago.portalventas.net/sistema/images/gestopago/referencias/}") String referenciaBaseUrl) {
        this.tokenService = tokenService;
        this.logoBaseUrl = normalizarBaseUrl(logoBaseUrl);
        this.referenciaBaseUrl = normalizarBaseUrl(referenciaBaseUrl);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Operation(summary = "Obtener logotipo PNG del servicio en GestoPago",
            description = "Descarga el logotipo oficial desde getServiceLogo (/sistema/images/gestopago/servicios/{idServicio}.png)")
    @GetMapping(value = "/logo/{idServicio}", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> obtenerLogoServicio(@PathVariable("idServicio") Long idServicio) {
        return descargarImagenRemota(logoBaseUrl, idServicio, ".png", MediaType.IMAGE_PNG);
    }

    @Operation(summary = "Obtener imagen JPG de ayuda de referencia en GestoPago",
            description = "Descarga la imagen oficial de referencia desde getReferenceImage (/sistema/images/gestopago/referencias/{idServicio}.jpg)")
    @GetMapping(value = "/referencia/{idServicio}", produces = MediaType.IMAGE_JPEG_VALUE)
    public ResponseEntity<byte[]> obtenerImagenReferencia(@PathVariable("idServicio") Long idServicio) {
        return descargarImagenRemota(referenciaBaseUrl, idServicio, ".jpg", MediaType.IMAGE_JPEG);
    }

    private ResponseEntity<byte[]> descargarImagenRemota(String baseUrl,
                                                         Long idServicio,
                                                         String extension,
                                                         MediaType mediaType) {
        if (idServicio == null || idServicio <= 0) {
            return ResponseEntity.badRequest().build();
        }

        String urlDestino = baseUrl + idServicio + extension;
        HttpResponse<byte[]> respuesta;
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(URI.create(urlDestino))
                    .timeout(Duration.ofSeconds(10))
                    .GET();

            resolverHeaderBearer().ifPresent(bearer -> builder.header(HEADER_AUTHORIZATION, bearer));
            respuesta = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("Descarga de imagen GestoPago interrumpida para idServicio={}: {}", idServicio, e.getMessage());
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        } catch (Exception e) {
            log.warn("No se pudo obtener imagen GestoPago desde {}: {}", urlDestino, e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY).build();
        }

        byte[] cuerpo = respuesta.body();
        if (respuesta.statusCode() == HttpStatus.OK.value() && cuerpo != null && cuerpo.length > 0) {
            return ResponseEntity.ok()
                    .contentType(mediaType)
                    .cacheControl(CacheControl.maxAge(1, TimeUnit.DAYS).cachePublic())
                    .body(cuerpo);
        }

        log.debug("Imagen GestoPago no disponible en {} (HTTP {})", urlDestino, respuesta.statusCode());
        return ResponseEntity.notFound().build();
    }

    private Optional<String> resolverHeaderBearer() {
        if (tokenService == null) {
            return Optional.empty();
        }
        try {
            return tokenService.obtenerTokenVigente()
                    .filter(t -> !t.isBlank())
                    .map(t -> {
                        String limpio = t.trim();
                        return limpio.toUpperCase(Locale.ROOT).startsWith("BEARER") ? limpio : "Bearer " + limpio;
                    });
        } catch (Exception e) {
            log.debug("Sin token GestoPago vigente para proxy de imagen (se intenta descarga directa): {}", e.getMessage());
            return Optional.empty();
        }
    }

    private static String normalizarBaseUrl(String baseUrl) {
        if (baseUrl == null || baseUrl.isBlank()) {
            return "";
        }
        String limpia = baseUrl.trim();
        return limpia.endsWith("/") ? limpia : limpia + "/";
    }
}
