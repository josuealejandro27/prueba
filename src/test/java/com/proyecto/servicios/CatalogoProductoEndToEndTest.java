package com.proyecto.servicios;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;

import ch.qos.logback.core.read.ListAppender;
import com.proyecto.servicios.entity.gestopago.GestoPagoToken;
import com.proyecto.servicios.entity.mongo.CatalogoProductosCache;
import com.proyecto.servicios.model.clientes.ClienteRequest;
import com.proyecto.servicios.model.clientes.ClienteResponse;
import com.proyecto.servicios.model.catalogo.ProductoDTO;
import com.proyecto.servicios.repositorys.catalogos.CatalogoEstadoCivilRepository;
import com.proyecto.servicios.repositorys.catalogos.CatalogoGenerosRepository;
import com.proyecto.servicios.repositorys.catalogos.CatalogoPaisRepository;
import com.proyecto.servicios.repositorys.clientes.CuentaBancariaRepository;
import com.proyecto.servicios.repositorys.clientes.PersonaFisicaRepository;
import com.proyecto.servicios.repositorys.clientes.UsuarioRepository;
import com.proyecto.servicios.repositorys.gestopago.GestoPagoTokenRepository;
import com.proyecto.servicios.repositorys.mongo.CatalogoProductosCacheRepository;
import com.proyecto.servicios.service.ClienteService;
import com.proyecto.servicios.service.ProductoCatalogoService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Prueba end-to-end de la integración del catálogo de productos:
 * <ul>
 *   <li>Servicio externo simulado (mock HTTP) consumido vía OpenFeign.</li>
 *   <li>Bearer Token resuelto desde la base de datos SQL (no desde properties).</li>
 *   <li>Política de reintentos + alerta crítica.</li>
 *   <li>Caché de MongoDB simulada en memoria y consulta vía endpoint local.</li>
 * </ul>
 * No requiere servicios externos ni credenciales reales: PostgreSQL se sustituye
 * por H2 en memoria (modo PostgreSQL), MongoDB por un repositorio en memoria y
 * GestoPago por un mock HTTP local.
 * <p>
 * La prueba {@code upsertTokenConcurrente} valida el {@code INSERT ... ON CONFLICT}
 * nativo de PostgreSQL, que H2 no soporta. Solo se ejecuta cuando se apunta a un
 * PostgreSQL real con {@code -Dtest.db.url=jdbc:postgresql://...} (ver build.gradle).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class CatalogoProductoEndToEndTest {

    private static final String TOKEN_PRUEBA = "Bearer TOKEN_E2E_123";
    /** Token que devuelve el auth simulado y que se guarda en la BD SQL de pruebas. */
    private static final String TOKEN_DESDE_BD = "Bearer token-mock";
    private static final int ID_DISTRIBUIDOR_PRUEBA = 999;
    private static final String CODIGO_DISPOSITIVO_PRUEBA = "TEST-CATALOGO-E2E";

    private static HttpServer server;
    private static int puertoMock;

    /** 0 = responder 200 siempre; 1 = responder 500 siempre. */
    private static final AtomicInteger MODO = new AtomicInteger(0);
    private static final AtomicInteger LLAMADAS_PRODUCTOS = new AtomicInteger(0);
    private static final String[] AUTH_RECIBIDO = new String[1];
    private static final String[] ACCEPT_RECIBIDO = new String[1];

    /** Captura la caché existente justo después del arranque, antes del primer deleteAll. */
    private static Boolean cacheEnArranque;

    @BeforeAll
    static void levantarServicioExternoMock() throws IOException {
        server = HttpServer.create(new InetSocketAddress(0), 0);
        puertoMock = server.getAddress().getPort();
        server.createContext("/sistema/service/getProductList.do", exchange -> {
            LLAMADAS_PRODUCTOS.incrementAndGet();
            AUTH_RECIBIDO[0] = exchange.getRequestHeaders().getFirst("Authorization");
            ACCEPT_RECIBIDO[0] = exchange.getRequestHeaders().getFirst("Accept");
            if (MODO.get() == 1) {
                responder(exchange, 500, "{\"message\":\"error interno\"}");
            } else {
                responderXml(exchange, """
                        <?xml version='1.0' encoding='UTF-8'?><RESPONSE> <MENSAJE><CODIGO>01</CODIGO><TEXTO>Operacion realizada con exito</TEXTO></MENSAJE><PRODUCTOS><producto servicio='Bebidas' producto='Coca Cola 600ml' idServicio='10' idProducto='101' idCatTipoServicio='1' tipoFront='1' hasDigitoVerificador='false' precio='15.50' showAyuda='false' tipoReferencia='a'><legend><![CDATA[Cupon]]></legend></producto><producto servicio='Botanas' producto='Sabritas 45g' idServicio='11' idProducto='102' idCatTipoServicio='1' tipoFront='1' hasDigitoVerificador='false' precio='22.00' showAyuda='false' tipoReferencia='a'><legend><![CDATA[Cupon]]></legend></producto></PRODUCTOS></RESPONSE>
                        """);
            }
        });
        server.createContext("/sistema/app/jwt-gp/authenticate/", exchange ->
                responder(exchange, 200, "{\"token\":\"token-mock\",\"token_type\":\"Bearer\",\"expires_in\":3600}"));
        server.start();
    }

    @AfterAll
    static void apagarServicioExternoMock() {
        if (server != null) {
            server.stop(0);
        }
    }

    private static void responder(HttpExchange exchange, int status, String cuerpo) throws IOException {
        byte[] bytes = cuerpo.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    /** Responde 200 con Content-Type text/xml (formato real del catálogo). */
    private static void responderXml(HttpExchange exchange, String cuerpo) throws IOException {
        byte[] bytes = cuerpo.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/xml;charset=UTF-8");
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    @DynamicPropertySource
    static void propiedades(DynamicPropertyRegistry registry) {
        registry.add("gestopago.productos.url", () -> "http://localhost:" + puertoMock);
        registry.add("gestopago.productos.token", () -> TOKEN_PRUEBA);
        registry.add("gestopago.productos.reintentos.espera-ms", () -> "10");
        // El refresh de token también se redirige al mock: sin llamadas a internet
        registry.add("gestopago.auth.url", () -> "http://localhost:" + puertoMock);
        // Credenciales aisladas de prueba: no se toca el token real del distribuidor
        registry.add("gestopago.auth.id-distribuidor", () -> String.valueOf(ID_DISTRIBUIDOR_PRUEBA));
        registry.add("gestopago.auth.codigo-dispositivo", () -> CODIGO_DISPOSITIVO_PRUEBA);
        registry.add("spring.data.mongodb.database", () -> "catalogo_cache_e2e_test");
        // Puerto sin servicio: si el repositorio en memoria no se usara, la prueba
        // fallaría en vez de conectarse silenciosamente a un MongoDB local.
        registry.add("spring.data.mongodb.uri", () -> "mongodb://127.0.0.1:1/catalogo_cache_e2e_test");
        // Base de datos H2 aislada en memoria para pruebas E2E
        registry.add("spring.datasource.url", () -> System.getProperty("test.db.url",
                "jdbc:h2:mem:catalogo_e2e;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1"));
        registry.add("spring.datasource.username", () -> System.getProperty("test.db.user", "sa"));
        registry.add("spring.datasource.password", () -> System.getProperty("test.db.password", ""));
        registry.add("spring.datasource.driver-class-name", () -> System.getProperty("test.db.driver", "org.h2.Driver"));
        registry.add("jwt.secret", () -> "clave_secreta_jwt_para_pruebas_e2e_de_al_menos_32_bytes_12345");
        registry.add("spring.jpa.properties.hibernate.dialect", () -> "org.hibernate.dialect.H2Dialect");
        registry.add("spring.flyway.locations", () -> "classpath:db/migration_test");
    }

    @org.springframework.boot.test.context.TestConfiguration
    static class TestMongoConfig {
        private final java.util.Map<String, CatalogoProductosCache> store = new java.util.concurrent.ConcurrentHashMap<>();

        @org.springframework.context.annotation.Bean
        @org.springframework.context.annotation.Primary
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
            org.mockito.Mockito.doAnswer(inv -> {
                store.clear();
                return null;
            }).when(mockRepo).deleteAll();
            org.mockito.Mockito.when(mockRepo.count())
                    .thenAnswer(inv -> (long) store.size());
            return mockRepo;
        }
    }

    @Autowired
    private ProductoCatalogoService productoCatalogoService;

    @Autowired
    private CatalogoProductosCacheRepository cacheRepository;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private GestoPagoTokenRepository tokenRepository;

    @Autowired
    private PersonaFisicaRepository personaFisicaRepository;

    @Autowired
    private CuentaBancariaRepository cuentaBancariaRepository;

    @Autowired
    private CatalogoGenerosRepository catalogoGenerosRepository;

    @Autowired
    private CatalogoPaisRepository catalogoPaisRepository;

    @Autowired
    private CatalogoEstadoCivilRepository catalogoEstadoCivilRepository;

    @Autowired
    private ClienteService clienteService;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private com.proyecto.servicios.service.SesionService sesionService;

    @Autowired
    private TestRestTemplate testRestTemplate;

    @Value("${jwt.secret}")
    private String jwtSecret;

    private ResponseEntity<String> consultarCatalogoAutenticado() {
        com.proyecto.servicios.entity.clientes.Usuario usuario = usuarioRepository.findByCorreo("test-catalogo@empresa.com")
                .orElseGet(() -> {
                    com.proyecto.servicios.entity.clientes.Usuario u = new com.proyecto.servicios.entity.clientes.Usuario();
                    u.setCorreo("test-catalogo@empresa.com");
                    u.setActivo(true);
                    u.setProveedor("LOCAL");
                    return usuarioRepository.save(u);
                });

        String token = Jwts.builder()
                .setSubject(usuario.getCorreo())
                .setExpiration(new Date(System.currentTimeMillis() + 60000))
                .signWith(Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8)), SignatureAlgorithm.HS256)
                .compact();

        sesionService.registrarNuevaSesion(usuario, token, "TEST", "E2E_TEST", "127.0.0.1");

        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return testRestTemplate.exchange("/catalogo/productos", HttpMethod.POST, new HttpEntity<>(headers), String.class);
    }

    @BeforeEach
    void preparar() {
        if (cacheEnArranque == null) {
            cacheEnArranque = cacheRepository.findById(CatalogoProductosCache.LLAVE_UNICA).isPresent();
        }
        MODO.set(0);
        LLAMADAS_PRODUCTOS.set(0);
        AUTH_RECIBIDO[0] = null;
        ACCEPT_RECIBIDO[0] = null;
        cacheRepository.deleteAll();
        asegurarTokenEnBaseDeDatos();
    }

    /**
     * Deja en la BD SQL de pruebas el token que el auth simulado devuelve.
     * <p>
     * El refresco programado del token usa el {@code INSERT ... ON CONFLICT} nativo
     * de PostgreSQL, que H2 no soporta; por eso la prueba siembra la fila con JPA
     * (portable entre H2 y PostgreSQL) para validar que el interceptor Feign lee
     * el Bearer de la base de datos y no del valor de respaldo de properties.
     */
    private void asegurarTokenEnBaseDeDatos() {
        boolean existe = tokenRepository
                .findByIdDistribuidorAndCodigoDispositivo(ID_DISTRIBUIDOR_PRUEBA, CODIGO_DISPOSITIVO_PRUEBA)
                .isPresent();
        if (existe) {
            return;
        }
        GestoPagoToken token = new GestoPagoToken();
        token.setIdDistribuidor(ID_DISTRIBUIDOR_PRUEBA);
        token.setCodigoDispositivo(CODIGO_DISPOSITIVO_PRUEBA);
        token.setToken("token-mock");
        token.setTokenType("Bearer");
        token.setExpiresIn(3600L);
        token.setActivo(true);
        tokenRepository.save(token);
    }

    @Test
    @DisplayName("Los repositorios JPA de clientes y catálogos se registran y consultan la base de datos SQL")
    void repositoriosJpaDisponibles() {
        assertThat(usuarioRepository.count()).isGreaterThanOrEqualTo(0);
        assertThat(personaFisicaRepository.findByIdWithDetails(-1L)).isEmpty();
        assertThat(cuentaBancariaRepository.count()).isGreaterThanOrEqualTo(0);
        assertThat(catalogoGenerosRepository.count()).isGreaterThanOrEqualTo(0);
    }

    @Test
    @EnabledIfSystemProperty(
            named = "test.db.url",
            matches = "jdbc:postgresql:.*",
            disabledReason = "H2 no soporta el INSERT ... ON CONFLICT DO UPDATE nativo de PostgreSQL. "
                    + "Ejecute con -Dtest.db.url=jdbc:postgresql://... para validar el upsert real.")
    @DisplayName("Dos renovaciones simultáneas insertan un solo token y las posteriores conservan su ID (PostgreSQL real)")
    void upsertTokenConcurrente() throws Exception {
        int distribuidorPrueba = 9999;
        String dispositivoPrueba = "TEST-UPSERT-" + UUID.randomUUID();
        var executor = Executors.newFixedThreadPool(2);
        var iniciar = new CountDownLatch(1);
        try {
            var primera = executor.submit(() -> {
                try {
                    if (!iniciar.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("No arrancó la prueba concurrente");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                }
                tokenRepository.guardarOActualizar(distribuidorPrueba, dispositivoPrueba, "token-1", "Bearer", 3600L);
            });
            var segunda = executor.submit(() -> {
                try {
                    if (!iniciar.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("No arrancó la prueba concurrente");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                }
                tokenRepository.guardarOActualizar(distribuidorPrueba, dispositivoPrueba, "token-2", "Bearer", 3600L);
            });
            iniciar.countDown();
            primera.get(10, TimeUnit.SECONDS);
            segunda.get(10, TimeUnit.SECONDS);

            var guardado = tokenRepository.findByIdDistribuidorAndCodigoDispositivo(distribuidorPrueba, dispositivoPrueba).orElseThrow();
            Integer id = guardado.getId();
            assertThat(guardado.getToken()).isIn("token-1", "token-2");

            tokenRepository.guardarOActualizar(distribuidorPrueba, dispositivoPrueba, "token-3", "Bearer", 3600L);
            var renovado = tokenRepository.findByIdDistribuidorAndCodigoDispositivo(distribuidorPrueba, dispositivoPrueba).orElseThrow();
            assertThat(renovado.getId()).isEqualTo(id);
            assertThat(renovado.getToken()).isEqualTo("token-3");
        } finally {
            iniciar.countDown();
            executor.shutdownNow();
            tokenRepository.findByIdDistribuidorAndCodigoDispositivo(distribuidorPrueba, dispositivoPrueba)
                    .ifPresent(token -> tokenRepository.deleteById(token.getId()));
        }
    }

    @Test
    @Transactional("sfTransactionManager")
    @DisplayName("El alta de cliente guarda domicilio, información laboral, cuenta y usuario (con rollback)")
    void altaClientePersisteRelaciones() {
        ClienteRequest request = new ClienteRequest();
        request.setNombre("Prueba");
        request.setApellidoPaterno("Integracion");
        request.setApellidoMaterno("Temporal");
        request.setFechaNacimiento(java.sql.Date.valueOf("1990-01-01"));
        String sufijo = String.format("%02d", Math.floorMod(UUID.randomUUID().hashCode(), 100));
        request.setCurp("TEST900101HDFABC" + sufijo);
        request.setRfc("TEST900101A" + sufijo);
        request.setGeneroId(catalogoGenerosRepository.findAll().get(0).getId());
        request.setNacionalidadId(catalogoPaisRepository.findAll().get(0).getId());
        request.setEstadoCivilId(catalogoEstadoCivilRepository.findAll().get(0).getId());
        request.setCorreo("test-" + UUID.randomUUID() + "@example.com");
        request.setLada((short) 52);
        request.setNumeroTelefono(5512345678L);
        request.setCalle("Calle Prueba");
        request.setNoExterior((short) 10);
        request.setColonia("Centro");
        request.setMunicipio("Ciudad");
        request.setEstado("Estado");
        request.setCp(12345);
        request.setPais("Mexico");
        request.setOcupacion("Empleado");
        request.setEmpresa("Empresa Prueba");
        request.setIngresoMensual(new BigDecimal("12000.00"));
        request.setSaldoInicial(BigDecimal.ZERO);
        request.setPassword("Prueba123!");

        ClienteResponse creado = clienteService.crearCliente(request);
        entityManager.flush();
        entityManager.clear();

        var cliente = personaFisicaRepository.findByIdWithDetails(creado.getId()).orElseThrow();
        assertThat(cliente.getDomicilio().getCalle()).isEqualTo("Calle Prueba");
        assertThat(cliente.getInformacionLaboral().getNumeroTelefono()).isEqualTo(5512345678L);
        assertThat(usuarioRepository.findByClienteId(cliente.getId())).isPresent();
        assertThat(cuentaBancariaRepository.findByPersonaFisicaId(cliente.getId())).isNotEmpty();
    }

    @Test
    @DisplayName("Al iniciar la aplicación se ejecuta sola la sincronización y llena MongoDB")
    void sincronizaAutomaticamenteAlArrancar() {
        assertThat(cacheEnArranque)
                .as("El ApplicationReadyEvent debe haber guardado el catálogo en la caché")
                .isTrue();
    }

    @Test
    @DisplayName("Almacenar elimina el catálogo anterior y registra solo el nuevo")
    void almacenanEliminaElAnteriorYRegistraElNuevo() {
        // Semilla: catálogo viejo obsoleto con productos que ya no existen
        cacheRepository.save(CatalogoProductosCache.builder()
                .id(CatalogoProductosCache.LLAVE_UNICA)
                .productos(java.util.List.of(ProductoDTO.builder()
                        .idProducto(999L).producto("SKU-VIEJO-999").build()))
                .build());
        assertThat(cacheRepository.count()).isEqualTo(1);

        productoCatalogoService.sincronizarCatalogo();

        // Solo queda 1 documento y ya no contiene el producto viejo
        assertThat(cacheRepository.count()).isEqualTo(1);
        CatalogoProductosCache cache = cacheRepository
                .findById(CatalogoProductosCache.LLAVE_UNICA).orElseThrow();
        assertThat(cache.getProductos()).hasSize(2);
        assertThat(cache.getProductos())
                .extracting(ProductoDTO::getProducto)
                .containsExactly("Coca Cola 600ml", "Sabritas 45g")
                .doesNotContain("SKU-VIEJO-999");
    }

    @Test
    @DisplayName("Si el servicio externo falla, el catálogo anterior NO se borra")
    void falloExternoConservaElCatalogoAnterior() {
        cacheRepository.save(CatalogoProductosCache.builder()
                .id(CatalogoProductosCache.LLAVE_UNICA)
                .productos(java.util.List.of(ProductoDTO.builder()
                        .idProducto(555L).producto("SKU-CONSERVADO").build()))
                .build());

        MODO.set(1); // el servicio externo responde 500 siempre
        productoCatalogoService.sincronizarCatalogo();

        CatalogoProductosCache cache = cacheRepository
                .findById(CatalogoProductosCache.LLAVE_UNICA).orElseThrow();
        assertThat(cache.getProductos())
                .extracting(ProductoDTO::getProducto)
                .containsExactly("SKU-CONSERVADO");
    }

    @Test
    @DisplayName("200 a la primera: sincroniza, cachea en MongoDB y el endpoint responde 200 con el JSON")
    void flujoExitosoEndToEnd() {
        productoCatalogoService.sincronizarCatalogo();

        // 1 sola llamada: sin reintentos
        assertThat(LLAMADAS_PRODUCTOS.get()).isEqualTo(1);

        // El Bearer Token vino de la base de datos SQL (sembrado por la prueba),
        // no de application.properties (TOKEN_PRUEBA solo queda como respaldo)
        assertThat(AUTH_RECIBIDO[0]).isEqualTo(TOKEN_DESDE_BD)
                .isNotEqualTo(TOKEN_PRUEBA);

        // Negociación explícita: el servicio externo responde XML
        // (su modo JSON devuelve productos duplicados: bug del origen)
        assertThat(ACCEPT_RECIBIDO[0]).contains("application/xml");

        // Caché en MongoDB
        CatalogoProductosCache cache = cacheRepository
                .findById(CatalogoProductosCache.LLAVE_UNICA).orElseThrow();
        assertThat(cache.getProductos()).hasSize(2);

        // Endpoint local: 200 + JSON del catálogo
        ResponseEntity<String> respuesta =
                consultarCatalogoAutenticado();

        assertThat(respuesta.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(respuesta.getBody())
                .contains("\"code\":\"200\"")
                .contains("Coca Cola 600ml")
                .contains("Sabritas 45g")
                .contains("\"total\":2");
    }

    @Test
    @DisplayName("Servicio externo con 500: reintenta hasta agotar intentos, emite alerta CRITICAL y no cachea")
    void falloPersistenteDisparaAlertaCritica() {
        MODO.set(1);

        Logger logger = (Logger) LoggerFactory
                .getLogger("com.proyecto.servicios.service.Impl.ProductoCatalogoServiceImpl");
        ListAppender<ch.qos.logback.classic.spi.ILoggingEvent> appender = new ListAppender<>();
        appender.start();

        Level nivelOriginal = logger.getLevel();
        logger.setLevel(Level.INFO);
        logger.addAppender(appender);

        try {
            productoCatalogoService.sincronizarCatalogo();
        } finally {
            logger.detachAppender(appender);
            logger.setLevel(nivelOriginal);
        }

        // Reintentó 3 veces (intento inicial + 2 reintentos)
        assertThat(LLAMADAS_PRODUCTOS.get()).isEqualTo(3);

        // No guardó caché con datos corruptos
        assertThat(cacheRepository.findById(CatalogoProductosCache.LLAVE_UNICA)).isEmpty();

        // Alerta crítica registrada
        boolean alertaCritica = appender.list.stream()
                .anyMatch(event -> event.getLevel() == Level.ERROR
                        && event.getFormattedMessage().contains("CRITICAL"));
        assertThat(alertaCritica)
                .as("Se debe registrar una alerta CRITICAL tras agotar los reintentos")
                .isTrue();
    }

    @Test
    @DisplayName("Caché vacía: el endpoint responde 404 con el código del ApiResponseEnum")
    void cacheVaciaResponde404() {
        ResponseEntity<String> respuesta =
                consultarCatalogoAutenticado();

        assertThat(respuesta.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(respuesta.getBody())
                .contains("\"code\":\"CAT001\"")
                .contains("no se encuentra disponible");
    }

    @Test
    @DisplayName("La sincronización es idempotente: una segunda corrida actualiza el mismo documento")
    void sincronizacionEsIdempotente() {
        productoCatalogoService.sincronizarCatalogo();
        String primeraLlave = cacheRepository
                .findById(CatalogoProductosCache.LLAVE_UNICA).orElseThrow().getId();

        productoCatalogoService.sincronizarCatalogo();

        assertThat(cacheRepository.count()).isEqualTo(1);
        CatalogoProductosCache cache = cacheRepository
                .findById(CatalogoProductosCache.LLAVE_UNICA).orElseThrow();
        assertThat(cache.getId()).isEqualTo(primeraLlave);
        assertThat(cache.getFechaActualizacion()).isNotNull();
        assertThat(cache.getProductos()).hasSize(2);
    }
}
