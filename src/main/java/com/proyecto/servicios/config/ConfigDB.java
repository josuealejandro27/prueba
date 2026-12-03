package com.proyecto.servicios.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.persistence.EntityManagerFactory;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import javax.sql.DataSource;
import java.util.HashMap;
import java.util.Map;

@Configuration
@EnableTransactionManagement
@Slf4j
@EnableJpaRepositories(
        basePackages = {
                "com.proyecto.servicios.repositorys.sf",
                "com.proyecto.servicios.repositorys.gestopago",
                "com.proyecto.servicios.repositorys.catalogos",
                "com.proyecto.servicios.repositorys.clientes",
                "com.proyecto.servicios.repositorys.transacciones",
                "com.proyecto.servicios.repositorys.seguridad"
        },
        transactionManagerRef = "sfTransactionManager",
        entityManagerFactoryRef = "sfEntityManagerFactory"
)
public class ConfigDB {

    private static final String JDBC_POSTGRES_PREFIX = "jdbc:postgresql://";
    private static final String DEFAULT_POSTGRES_DB = "postgres";

    private final Environment env;

    public ConfigDB(Environment env) {
        this.env = env;
    }

    @Bean(name = "sfDatasource")
    public DataSource sfDatasource() {
        HikariConfig config = new HikariConfig();
        try {
            String rawJdbcUrl = resolverRawJdbcUrl();
            String username = resolverUsername();
            String password = resolverPassword();

            String[] conexion = procesarCredencialesYUrl(rawJdbcUrl, username, password);
            String cleanJdbcUrl = conexion[0];
            String resolvedUser = conexion[1];
            String resolvedPass = conexion[2];

            log.info("Inicializando DataSource principal para base de datos (Host/DB: {}, Usuario: {})",
                    extraerHostYBaseDeDatos(cleanJdbcUrl), resolvedUser);

            config.setJdbcUrl(cleanJdbcUrl);
            config.setUsername(resolvedUser);
            config.setPassword(resolvedPass);
            config.setMaximumPoolSize(intProp("spring.datasource.hikari.maximum-pool-size", 10));
            config.setMinimumIdle(intProp("spring.datasource.hikari.minimum-idle", 2));
            config.setMaxLifetime(longProp("spring.datasource.hikari.max-lifetime", 60000));
            config.setConnectionTimeout(longProp("spring.datasource.hikari.connection-timeout", 5000));
            config.setValidationTimeout(longProp("spring.datasource.hikari.validation-timeout", 5000));
            config.setIdleTimeout(longProp("spring.datasource.hikari.idle-timeout", 600000));
            config.setKeepaliveTime(longProp("spring.datasource.hikari.keepalive-time", 20000));
            config.setConnectionTestQuery("SELECT 1");
            config.setPoolName("sfDatasource");
            config.addDataSourceProperty("prepareThreshold", "0");
            config.addDataSourceProperty("preparedStatementCacheQueries", "0");

            return new HikariDataSource(config);
        } catch (Exception e) {
            log.error("Error fatal inicializando el pool de conexiones de base de datos:", e);
            throw new IllegalStateException("No se pudo inicializar el DataSource principal", e);
        }
    }

    private String resolverRawJdbcUrl() {
        String rawJdbcUrl = env.getProperty("spring.datasource.url");
        if (rawJdbcUrl == null || rawJdbcUrl.trim().isEmpty()) {
            rawJdbcUrl = env.getProperty("SUPABASE_DB_URL");
        }
        if (rawJdbcUrl == null || rawJdbcUrl.trim().isEmpty()) {
            rawJdbcUrl = env.getProperty("DB_URL");
        }
        if (rawJdbcUrl == null || rawJdbcUrl.trim().isEmpty()) {
            String host = env.getProperty("SUPABASE_DB_HOST", "aws-0-us-east-1.pooler.supabase.com");
            String port = env.getProperty("SUPABASE_DB_PORT", "5432");
            String db = env.getProperty("SUPABASE_DB_NAME", DEFAULT_POSTGRES_DB);
            rawJdbcUrl = JDBC_POSTGRES_PREFIX + host + ":" + port + "/" + db + "?sslmode=require";
        }
        return rawJdbcUrl;
    }

    private String resolverUsername() {
        String username = env.getProperty("spring.datasource.username");
        if (username == null || username.trim().isEmpty()) {
            username = env.getProperty("SUPABASE_DB_USERNAME");
        }
        if (username == null || username.trim().isEmpty()) {
            username = env.getProperty("DB_USERNAME");
        }
        if (username == null || username.trim().isEmpty()) {
            username = "postgres.odwnbycqnyxaohqnyjbv";
        }
        return username;
    }

    private String resolverPassword() {
        String password = env.getProperty("spring.datasource.password");
        if (password == null || password.trim().isEmpty()) {
            password = env.getProperty("SUPABASE_DB_PASSWORD");
        }
        if (password == null || password.trim().isEmpty()) {
            password = env.getProperty("DB_PASSWORD");
        }
        return password != null ? password : "";
    }

    private String normalizarJdbcUrl(String url) {
        if (url == null || url.isBlank()) {
            return JDBC_POSTGRES_PREFIX + "aws-0-us-east-1.pooler.supabase.com:5432/" + DEFAULT_POSTGRES_DB + "?sslmode=require";
        }
        String cleanUrl = url.trim();
        if (cleanUrl.startsWith("postgres://")) {
            cleanUrl = JDBC_POSTGRES_PREFIX + cleanUrl.substring("postgres://".length());
        } else if (cleanUrl.startsWith("postgresql://")) {
            cleanUrl = JDBC_POSTGRES_PREFIX + cleanUrl.substring("postgresql://".length());
        }
        return cleanUrl;
    }

    private String[] procesarCredencialesYUrl(String rawUrl, String defaultUser, String defaultPass) {
        String url = normalizarJdbcUrl(rawUrl);
        int atIndex = url.indexOf('@');
        int slashSlashIndex = url.indexOf("://");
        if (atIndex > -1 && slashSlashIndex > -1 && atIndex > slashSlashIndex + 3) {
            return extraerCredencialesDeUrl(url, slashSlashIndex, atIndex, defaultUser, defaultPass);
        }
        return new String[]{url, defaultUser, defaultPass};
    }

    private String[] extraerCredencialesDeUrl(String url, int slashSlashIndex, int atIndex, String defaultUser, String defaultPass) {
        String userInfo = url.substring(slashSlashIndex + 3, atIndex);
        String restOfUrl = url.substring(atIndex + 1);
        String protocolPrefix = url.substring(0, slashSlashIndex + 3);
        String cleanedUrl = protocolPrefix + restOfUrl;

        String finalUser = defaultUser;
        String finalPass = defaultPass;
        int colonIndex = userInfo.indexOf(':');
        if (colonIndex > -1) {
            if (esUsuarioPorDefecto(finalUser)) {
                finalUser = userInfo.substring(0, colonIndex);
            }
            if (finalPass == null || finalPass.isBlank()) {
                finalPass = userInfo.substring(colonIndex + 1);
            }
        } else if (esUsuarioPorDefecto(finalUser)) {
            finalUser = userInfo;
        }
        return new String[]{cleanedUrl, finalUser, finalPass};
    }

    private boolean esUsuarioPorDefecto(String user) {
        return user == null || user.isBlank() || DEFAULT_POSTGRES_DB.equals(user);
    }

    private String extraerHostYBaseDeDatos(String jdbcUrl) {
        if (jdbcUrl == null) return "desconocido";
        int idx = jdbcUrl.indexOf("://");
        if (idx > -1) {
            return jdbcUrl.substring(idx + 3);
        }
        return jdbcUrl;
    }

    private int intProp(String key, int fallback) {
        String v = env.getProperty(key);
        return v != null ? Integer.parseInt(v) : fallback;
    }

    private long longProp(String key, long fallback) {
        String v = env.getProperty(key);
        return v != null ? Long.parseLong(v) : fallback;
    }

    @Bean(name = "sfEntityManagerFactory")
    @DependsOn("flyway")
    public LocalContainerEntityManagerFactoryBean sfEntityManagerFactory() {
        LocalContainerEntityManagerFactoryBean em = new LocalContainerEntityManagerFactoryBean();
        try {
            em.setDataSource(sfDatasource());
            em.setPackagesToScan(
                    "com.proyecto.servicios.entity.sf",
                    "com.proyecto.servicios.entity.gestopago",
                    "com.proyecto.servicios.entity.catalogos",
                    "com.proyecto.servicios.entity.clientes",
                    "com.proyecto.servicios.entity.transacciones",
                    "com.proyecto.servicios.entity.seguridad"
            );
            em.setPersistenceUnitName("sfDatasource");
            HibernateJpaVendorAdapter vendorAdapter = new HibernateJpaVendorAdapter();
            em.setJpaVendorAdapter(vendorAdapter);
            Map<String, Object> properties = new HashMap<>();
            String ddlAuto = env.getProperty("spring.jpa.hibernate.ddl-auto", "none");
            properties.put("hibernate.hbm2ddl.auto", ddlAuto);
            properties.put("hibernate.show-sql", Boolean.parseBoolean(env.getProperty("spring.jpa.show-sql", "false")));
            String dialect = env.getProperty("spring.jpa.properties.hibernate.dialect");
            if (dialect == null || dialect.isBlank()) {
                dialect = "org.hibernate.dialect.PostgreSQLDialect";
            }
            properties.put("hibernate.dialect", dialect);
            properties.put("jakarta.persistence.query.timeout",
                    intProp("spring.jpa.properties.jakarta.persistence.query.timeout", 10000));
            em.setJpaPropertyMap(properties);
            return em;
        } catch (Exception e) {
            log.error("Error fatal inicializando EntityManagerFactory:", e);
            throw new IllegalStateException("No se pudo inicializar sfEntityManagerFactory", e);
        }
    }

    @Bean(name = "sfTransactionManager")
    public PlatformTransactionManager sfTransactionManager(
            @Qualifier("sfEntityManagerFactory") EntityManagerFactory sfEntityManagerFactory) {
        return new JpaTransactionManager(sfEntityManagerFactory);
    }
}
