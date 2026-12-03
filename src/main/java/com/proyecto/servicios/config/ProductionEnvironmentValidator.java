package com.proyecto.servicios.config;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Validador de arranque para el perfil de producción ({@code prod}).
 * Garantiza que la aplicación falle de forma clara y segura (fail-fast) si faltan
 * variables de entorno críticas de base de datos (Supabase y MongoDB) o seguridad JWT.
 * Si las credenciales de Gestopago no están presentes, emite una advertencia operativa
 * permitiendo que las transacciones registren el rechazo (-1) en el historial.
 */
@Slf4j
@Component
@Profile("prod")
public class ProductionEnvironmentValidator {

    private final Environment env;

    public ProductionEnvironmentValidator(Environment env) {
        this.env = env;
    }

    @PostConstruct
    public void validarVariablesObligatorias() {
        validarEntorno(env);
    }

    public static void validarEntorno(Environment env) {
        List<String> faltantesOInvalidas = new ArrayList<>();

        verificarPropiedad(env, "spring.datasource.url", "SUPABASE_DB_URL / DB_URL / SPRING_DATASOURCE_URL", faltantesOInvalidas);
        verificarPropiedad(env, "spring.datasource.username", "SUPABASE_DB_USERNAME / DB_USERNAME / SPRING_DATASOURCE_USERNAME", faltantesOInvalidas);
        verificarPropiedad(env, "spring.datasource.password", "SUPABASE_DB_PASSWORD / DB_PASSWORD / SPRING_DATASOURCE_PASSWORD", faltantesOInvalidas);
        verificarPropiedad(env, "spring.data.mongodb.uri", "MONGODB_URI", faltantesOInvalidas);

        String jwtSecret = env.getProperty("jwt.secret");
        if (jwtSecret == null || jwtSecret.isBlank() || jwtSecret.getBytes(StandardCharsets.UTF_8).length < 32) {
            faltantesOInvalidas.add("JWT_SECRET (mínimo 32 bytes / 256 bits)");
        }

        String codigoDispositivo = env.getProperty("gestopago.auth.codigo-dispositivo");
        if (codigoDispositivo == null || codigoDispositivo.isBlank()) {
            log.warn("GESTOPAGO_DISPOSITIVO_CODIGO no configurado: las consultas a Gestopago registrarán código -1 en el historial de rechazos.");
        }

        if (!faltantesOInvalidas.isEmpty()) {
            String mensaje = "Fallo crítico de configuración para producción. Variables faltantes o inválidas: "
                    + String.join(", ", faltantesOInvalidas);
            log.error(mensaje);
            throw new IllegalStateException(mensaje);
        }

        log.info("Validación de variables de entorno de producción completada satisfactoriamente.");
    }

    private static void verificarPropiedad(Environment env, String propertyKey, String nombreVariable, List<String> errores) {
        String valor = env.getProperty(propertyKey);
        if (valor == null || valor.isBlank()) {
            errores.add(nombreVariable);
        }
    }
}
