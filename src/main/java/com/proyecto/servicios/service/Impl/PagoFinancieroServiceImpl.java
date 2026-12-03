package com.proyecto.servicios.service.Impl;

import com.proyecto.servicios.client.GestoPagoTxClient;
import com.proyecto.servicios.entity.mongo.CatalogoProductosCache;
import com.proyecto.servicios.entity.transacciones.TransaccionFinanciera;
import com.proyecto.servicios.enums.ApiResponseEnum;
import com.proyecto.servicios.enums.EstadoTransaccion;
import com.proyecto.servicios.exception.CatalogoException;
import com.proyecto.servicios.exception.CuentaException;
import com.proyecto.servicios.exception.CuentaNoEncontradaException;
import com.proyecto.servicios.exception.SaldoInsuficienteException;
import com.proyecto.servicios.exception.TransaccionIdempotenciaException;
import com.proyecto.servicios.exception.UsuarioException;
import com.proyecto.servicios.model.catalogo.ProductoDTO;
import com.proyecto.servicios.model.gestopago.GestoPagoTxRequest;
import com.proyecto.servicios.model.gestopago.GestoPagoTxResponse;
import com.proyecto.servicios.model.transacciones.ConsultaTransaccionRequest;
import com.proyecto.servicios.model.transacciones.PagoRequest;
import com.proyecto.servicios.model.transacciones.PagoResponse;
import com.proyecto.servicios.repositorys.mongo.CatalogoProductosCacheRepository;
import com.proyecto.servicios.repositorys.transacciones.TransaccionFinancieraRepository;
import com.proyecto.servicios.service.GestoPagoCryptoService;
import com.proyecto.servicios.service.GestoPagoTokenService;
import com.proyecto.servicios.service.PagoFinancieroService;
import feign.FeignException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.net.SocketTimeoutException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Pattern;

@Service
@Slf4j
public class PagoFinancieroServiceImpl implements PagoFinancieroService {

    private static final DateTimeFormatter FORMATO_HORA = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Pattern PATRON_TELEFONO_10 = Pattern.compile("^\\d{10}$");
    private static final Pattern PATRON_NUMERICO = Pattern.compile("^\\d{4,40}$");
    private static final Pattern PATRON_REFERENCIA_ALFANUM = Pattern.compile("^[A-Za-z0-9\\-_]{4,100}$");
    private static final Pattern PATRON_REFERENCIA_LETRAS_SERVICIO = Pattern.compile("^[A-Za-z]{15,36}$");
    private static final String NOMBRE_CLIENTE_DEFECTO = "Estimado Cliente";

    private final TransaccionPersistenceHelper persistenceHelper;
    private final GestoPagoCryptoService cryptoService;
    private final GestoPagoTxClient txClient;
    private final TransaccionFinancieraRepository transaccionRepository;
    private final CatalogoProductosCacheRepository cacheRepository;
    private final GestoPagoTokenService tokenService;
    private final Integer idDistribuidorConfigurado;
    private final com.proyecto.servicios.service.OtpService otpService;
    private final com.proyecto.servicios.service.BrevoEmailService brevoEmailService;
    private final boolean otpRequeridoParaPagos;

    private final Map<String, ReentrantLock> locksPorIdempotencia = new ConcurrentHashMap<>();

    public PagoFinancieroServiceImpl(TransaccionPersistenceHelper persistenceHelper,
                                     GestoPagoCryptoService cryptoService,
                                     GestoPagoTxClient txClient,
                                     TransaccionFinancieraRepository transaccionRepository,
                                     CatalogoProductosCacheRepository cacheRepository,
                                     GestoPagoTokenService tokenService,
                                     com.proyecto.servicios.service.OtpService otpService,
                                     Integer idDistribuidorConfigurado,
                                     boolean otpRequeridoParaPagos) {
        this(persistenceHelper, cryptoService, txClient, transaccionRepository, cacheRepository,
                tokenService, otpService, null, idDistribuidorConfigurado, otpRequeridoParaPagos);
    }

    @Autowired
    public PagoFinancieroServiceImpl(TransaccionPersistenceHelper persistenceHelper,
                                     GestoPagoCryptoService cryptoService,
                                     GestoPagoTxClient txClient,
                                     TransaccionFinancieraRepository transaccionRepository,
                                     CatalogoProductosCacheRepository cacheRepository,
                                     GestoPagoTokenService tokenService,
                                     @Autowired(required = false) com.proyecto.servicios.service.OtpService otpService,
                                     @Autowired(required = false) com.proyecto.servicios.service.BrevoEmailService brevoEmailService,
                                     @Value("${gestopago.auth.id-distribuidor:0}") Integer idDistribuidorConfigurado,
                                     @Value("${app.security.otp.pago-requerido:false}") boolean otpRequeridoParaPagos) {
        this.persistenceHelper = persistenceHelper;
        this.cryptoService = cryptoService;
        this.txClient = txClient;
        this.transaccionRepository = transaccionRepository;
        this.cacheRepository = cacheRepository;
        this.tokenService = tokenService;
        this.otpService = otpService;
        this.brevoEmailService = brevoEmailService;
        this.idDistribuidorConfigurado = idDistribuidorConfigurado;
        this.otpRequeridoParaPagos = otpRequeridoParaPagos;
    }

    @Override
    public PagoResponse procesarPago(PagoRequest request) {
        String idempotencyKey = request.getIdempotencyKey() != null ? request.getIdempotencyKey().trim() : "";
        request.setIdempotencyKey(idempotencyKey);

        log.info("Iniciando procesamiento de pago: cuenta={}, monto={}, idServicio={}, idProducto={}, idempotencyKey={}",
                request.getNumeroCuenta(), request.getMonto(), request.getIdServicio(),
                request.getIdProducto(), idempotencyKey);

        ReentrantLock lock = locksPorIdempotencia.computeIfAbsent(idempotencyKey, k -> new ReentrantLock());
        if (!lock.tryLock()) {
            log.warn("Solicitud simultánea bloqueada para la misma idempotencyKey={}", idempotencyKey);
            throw new TransaccionIdempotenciaException(idempotencyKey);
        }

        try {
            Optional<PagoResponse> respuestaIdempotente = verificarIdempotenciaPrevia(request, idempotencyKey);
            if (respuestaIdempotente.isPresent()) {
                return respuestaIdempotente.get();
            }

            validarAutorizacionOtpSiCorresponde(request, idempotencyKey);

            ProductoDTO producto = validarOperacionContraCatalogo(request);

            TransaccionFinanciera tx;
            try {
                tx = persistenceHelper.iniciarYReservarSaldo(request);
            } catch (SaldoInsuficienteException sie) {
                log.warn("Saldo insuficiente para cuenta={}: {}. Registrando transacción RECHAZADA para historial y enviando comprobante por correo.",
                        request.getNumeroCuenta(), sie.getMessage());
                TransaccionFinanciera txRechazada = persistenceHelper.registrarTransaccionRechazadaPorSaldo(request, sie.getMessage());
                PagoResponse respRechazo = persistenceHelper.construirPagoResponse(txRechazada);
                completarDetallesYDespacharCorreo(txRechazada, respRechazo, producto);
                return respRechazo;
            }

            log.info("Fase 1 completada para tx folio={} con estado={}", tx.getFolio(), tx.getEstado());

            if (tx.getEstado() != EstadoTransaccion.EN_PROCESO) {
                log.info("Idempotencia en Fase 1: retornando transacción existente folio={} en estado={} sin reenviar al proveedor",
                        tx.getFolio(), tx.getEstado());
                PagoResponse respIdem = persistenceHelper.construirPagoResponse(tx);
                completarDetallesSinDespachar(tx, respIdem, producto);
                return respIdem;
            }

            return ejecutarFlujoConProveedor(request, tx, producto);
        } finally {
            lock.unlock();
            locksPorIdempotencia.remove(idempotencyKey, lock);
        }
    }

    private Optional<PagoResponse> verificarIdempotenciaPrevia(PagoRequest request, String idempotencyKey) {
        Optional<TransaccionFinanciera> txExistenteOpt = persistenceHelper.buscarPorIdempotenciaValidandoConsistencia(request);
        if (txExistenteOpt.isPresent()) {
            return Optional.of(resolverRespuestaIdempotente(txExistenteOpt.get(), request));
        }
        Optional<PagoResponse> previa = persistenceHelper.verificarIdempotencia(idempotencyKey);
        return previa.map(p -> resolverPagoResponsePrevia(p, request));
    }

    private void validarAutorizacionOtpSiCorresponde(PagoRequest request, String idempotencyKey) {
        boolean tieneTokenOtp = request.getOtpAuthToken() != null && !request.getOtpAuthToken().isBlank();
        if (otpRequeridoParaPagos || tieneTokenOtp) {
            if (otpService == null) {
                log.warn("Se requiere validación OTP para el pago pero OtpService no está configurado");
                throw new UsuarioException(
                        "SERVICIO_OTP_NO_DISPONIBLE",
                        "El servicio de validación de doble factor OTP no está disponible",
                        HttpStatus.SERVICE_UNAVAILABLE);
            }
            if (!tieneTokenOtp) {
                log.warn("Intento de pago sin token de autorización OTP para idempotencyKey={}", idempotencyKey);
                throw new UsuarioException(
                        "OTP_REQUERIDO",
                        "Esta operación requiere autorización previa mediante código OTP",
                        HttpStatus.UNAUTHORIZED);
            }
            boolean autorizacionValida = otpService.verificarAutorizacionOperacion(idempotencyKey, request.getOtpAuthToken());
            if (!autorizacionValida) {
                log.warn("Token de autorización OTP inválido, expirado o reutilizado para idempotencyKey={}", idempotencyKey);
                throw new UsuarioException(
                        "OTP_NO_AUTORIZADO",
                        "La autorización OTP es inválida, expiró o no corresponde a esta operación",
                        HttpStatus.UNAUTHORIZED);
            }
            log.info("Autorización OTP validada exitosamente para pago con idempotencyKey={}", idempotencyKey);
        }
    }

    private record ResultadoLiquidacion(TransaccionFinanciera tx, PagoResponse response) {}

    private PagoResponse ejecutarFlujoConProveedor(PagoRequest request, TransaccionFinanciera tx, ProductoDTO producto) {
        GestoPagoTxResponse responseGestopago;
        try {
            responseGestopago = invocarProveedorGestopago(request, tx);
        } catch (Exception e) {
            ResultadoLiquidacion fallo = manejarFalloComunicacionProveedor(tx, e);
            completarDetallesYDespacharCorreo(fallo.tx(), fallo.response(), producto);
            return fallo.response();
        }
        ResultadoLiquidacion liquidada = liquidarTransaccionLocal(tx, responseGestopago);
        completarDetallesYDespacharCorreo(liquidada.tx(), liquidada.response(), producto);
        return liquidada.response();
    }

    private GestoPagoTxResponse invocarProveedorGestopago(PagoRequest request, TransaccionFinanciera tx) {
        String horaLocal = LocalDateTime.now(Clock.systemDefaultZone()).format(FORMATO_HORA);
        String upc = (tx.getUpc() != null && !tx.getUpc().isBlank())
                ? tx.getUpc().trim()
                : TransaccionPersistenceHelper.generarONormalizarUpc10Digitos(request.getUpc());

        GestoPagoTxRequest txRequest = GestoPagoTxRequest.builder()
                .idProveedor(request.getIdDistribuidor())
                .idService(request.getIdServicio())
                .telefono(request.getReferencia())
                .horaLocal(horaLocal)
                .montoPago(request.getMonto())
                .upc(upc)
                .unidad("1")
                .build();

        String firma;
        try {
            firma = cryptoService.firmar(txRequest);
        } catch (Exception exFirma) {
            log.warn("Credenciales AES de Gestopago no disponibles para firma ({}); enviando consulta a API con firma de respaldo",
                    exFirma.getMessage());
            firma = "FIRMA_RESPALDO_SIN_CREDENCIALES";
        }
        txRequest.setFirma(firma);

        persistenceHelper.marcarEnviandoAProveedor(tx.getId());

        log.info("Enviando transacción a Gestopago sendTx.do: idProveedor={}, idService={}, ref={}",
                txRequest.getIdProveedor(), txRequest.getIdService(), txRequest.getTelefono());

        GestoPagoTxResponse responseGestopago = txClient.enviarTransaccion(txRequest);
        log.info("Respuesta recibida de Gestopago: codigo={}, folio={}, mensaje={}",
                responseGestopago != null ? responseGestopago.getCodigo() : "null",
                responseGestopago != null ? responseGestopago.getFolio() : "null",
                responseGestopago != null ? responseGestopago.getMensaje() : "null");

        if (responseGestopago != null && "06".equals(responseGestopago.getCodigo()) && tokenService != null) {
            log.warn("Gestopago reportó código 06 (token expirado/inválido). Solicitando renovación de token.");
            tokenService.renovarToken();
        }
        return responseGestopago;
    }

    private ResultadoLiquidacion manejarFalloComunicacionProveedor(TransaccionFinanciera tx, Exception e) {
        log.error("Fallo de comunicación al invocar sendTx.do para tx folio {}: {}", tx.getFolio(), e.getMessage());

        if (esFalloAutenticacionProveedor(e) && tokenService != null) {
            tokenService.renovarToken();
        }

        TransaccionFinanciera txFinal;
        if (esTimeout(e)) {
            txFinal = persistenceHelper.marcarTimeout(tx.getId(), e.getMessage());
        } else {
            txFinal = persistenceHelper.revertirPorFallaComunicacion(tx.getId(), e.getMessage());
        }
        PagoResponse resp = persistenceHelper.construirPagoResponse(txFinal);
        return new ResultadoLiquidacion(txFinal, resp);
    }

    private ResultadoLiquidacion liquidarTransaccionLocal(TransaccionFinanciera tx, GestoPagoTxResponse responseGestopago) {
        TransaccionFinanciera txFinal;
        if (responseGestopago != null && responseGestopago.esExitosa()) {
            log.info("Transacción aprobada por Gestopago (codigo={}). Consolidando débito para folio {}",
                    responseGestopago.getCodigo(), tx.getFolio());
            txFinal = persistenceHelper.liquidarExito(tx.getId(), responseGestopago);
        } else {
            log.warn("Transacción rechazada por Gestopago (codigo={}). Reversando saldo y guardando historial de rechazo para folio {}",
                    responseGestopago != null ? responseGestopago.getCodigo() : "-1", tx.getFolio());
            txFinal = persistenceHelper.liquidarRechazo(tx.getId(), responseGestopago);
        }
        PagoResponse resp = persistenceHelper.construirPagoResponse(txFinal);
        return new ResultadoLiquidacion(txFinal, resp);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public PagoResponse consultarTransaccion(ConsultaTransaccionRequest request) {
        String folioOClave = request.getFolio().trim();
        TransaccionFinanciera tx = transaccionRepository.findByFolio(folioOClave)
                .or(() -> transaccionRepository.findByIdempotencyKey(folioOClave))
                .orElseThrow(() -> new CuentaNoEncontradaException("Transacción no encontrada con folio/clave: " + folioOClave));

        // Validar que la transacción consultada pertenezca al usuario autenticado en el JWT (Anti-IDOR)
        persistenceHelper.validarPropiedadCuenta(tx.getCuenta());

        PagoResponse resp = persistenceHelper.construirPagoResponse(tx);
        completarDetallesSinDespachar(tx, resp, buscarProductoEnCatalogo(tx.getIdProducto()));
        return resp;
    }

    @Override
    public int recuperarTransaccionesPendientes(LocalDateTime umbral) {
        return persistenceHelper.recuperarTransaccionesPendientes(umbral);
    }

    @Override
    public PagoResponse conciliarTransaccionEnCustodia(Long txId,
                                                       boolean confirmadaExitosaEnProveedor,
                                                       String folioProveedor,
                                                       String motivoAuditoria) {
        TransaccionFinanciera tx = persistenceHelper.conciliarTransaccionEnCustodia(
                txId, confirmadaExitosaEnProveedor, folioProveedor, motivoAuditoria);
        return persistenceHelper.construirPagoResponse(tx);
    }

    @Scheduled(fixedDelayString = "${gestopago.tx.recuperacion.intervalo-ms:60000}")
    public void tareaProgramadaRecuperacionPendientes() {
        try {
            LocalDateTime umbral = LocalDateTime.now(Clock.systemDefaultZone()).minusSeconds(60);
            int recuperadas = recuperarTransaccionesPendientes(umbral);
            if (recuperadas > 0) {
                log.info("Tarea de recuperación procesó {} transacción(es) pendiente(s)", recuperadas);
            }
        } catch (Exception e) {
            log.error("Error ejecutando tarea programada de recuperación de transacciones: {}", e.getMessage());
        }
    }

    private PagoResponse resolverRespuestaIdempotente(TransaccionFinanciera existente, PagoRequest request) {
        EstadoTransaccion estado = existente.getEstado();
        if (estado == EstadoTransaccion.EN_PROCESO || estado == EstadoTransaccion.INICIADA) {
            throw new TransaccionIdempotenciaException(request.getIdempotencyKey());
        }
        if (estado == EstadoTransaccion.REVERTIDA) {
            throw new CuentaException("TRANSACCION_REVERTIDA",
                    "La clave de idempotencia pertenece a una operación revertida y no puede reutilizarse",
                    HttpStatus.CONFLICT);
        }
        log.info("Idempotencia: devolviendo resultado original en estado={} para clave={}", estado, request.getIdempotencyKey());
        PagoResponse resp = persistenceHelper.construirPagoResponse(existente);
        completarDetallesSinDespachar(existente, resp, buscarProductoEnCatalogo(existente.getIdProducto()));
        return resp;
    }

    private PagoResponse resolverPagoResponsePrevia(PagoResponse previa, PagoRequest request) {
        if (previa.getNumeroCuenta() != null && !Objects.equals(previa.getNumeroCuenta(), request.getNumeroCuenta())) {
            throw new CuentaException("IDEMPOTENCIA_CONFLICTO_DATOS",
                    "La clave de idempotencia ya fue utilizada con una cuenta distinta",
                    HttpStatus.CONFLICT);
        }
        if (previa.getMonto() != null && request.getMonto() != null
                && previa.getMonto().compareTo(request.getMonto()) != 0) {
            throw new CuentaException("IDEMPOTENCIA_CONFLICTO_DATOS",
                    "La clave de idempotencia ya fue utilizada con un importe distinto",
                    HttpStatus.CONFLICT);
        }
        EstadoTransaccion estado = previa.getEstado();
        if (estado == EstadoTransaccion.EN_PROCESO || estado == EstadoTransaccion.INICIADA) {
            throw new TransaccionIdempotenciaException(request.getIdempotencyKey());
        }
        if (estado == EstadoTransaccion.REVERTIDA) {
            throw new CuentaException("TRANSACCION_REVERTIDA",
                    "La clave de idempotencia pertenece a una operación revertida y no puede reutilizarse",
                    HttpStatus.CONFLICT);
        }
        log.info("Idempotencia: retornando transacción previa en estado={} con clave {}", estado, request.getIdempotencyKey());
        return previa;
    }

    /**
     * Valida en el servidor que el servicio, producto, disponibilidad,
     * precio/importe, UPC y referencia correspondan al catálogo oficial en MongoDB.
     */
    private ProductoDTO validarOperacionContraCatalogo(PagoRequest request) {
        if (cacheRepository == null) {
            return null;
        }

        if (request.getIdDistribuidor() == null || request.getIdDistribuidor() <= 0) {
            request.setIdDistribuidor(idDistribuidorConfigurado != null && idDistribuidorConfigurado > 0 ? idDistribuidorConfigurado : 1);
        }

        List<ProductoDTO> productos = obtenerProductosCatalogoValido();
        ProductoDTO producto = resolverProductoValido(productos, request);

        validarPrecioYUpc(producto, request);
        validarReferenciaSegunProducto(request.getReferencia(), producto);
        return producto;
    }

    private List<ProductoDTO> obtenerProductosCatalogoValido() {
        Optional<CatalogoProductosCache> cacheOpt = cacheRepository.findById(CatalogoProductosCache.LLAVE_UNICA);
        if (cacheOpt.isPresent()) {
            List<ProductoDTO> productosSnapshot = cacheOpt.get().getProductos();
            if (productosSnapshot != null && !productosSnapshot.isEmpty()) {
                return productosSnapshot;
            }
        }

        List<ProductoDTO> productosDocumentos = extraerProductosDeDocumentos(cacheRepository.findAll());
        if (!productosDocumentos.isEmpty()) {
            return productosDocumentos;
        }

        throw new CatalogoException(ApiResponseEnum.CATALOGO_NO_DISPONIBLE,
                "No se puede procesar el pago: el catálogo de productos no está disponible en MongoDB para verificar precios");
    }

    private List<ProductoDTO> extraerProductosDeDocumentos(List<CatalogoProductosCache> documentos) {
        if (documentos == null || documentos.isEmpty()) {
            return List.of();
        }
        List<ProductoDTO> lista = new ArrayList<>();
        for (CatalogoProductosCache doc : documentos) {
            agregarProductosDeDocumento(doc, lista);
        }
        return lista;
    }

    private void agregarProductosDeDocumento(CatalogoProductosCache doc, List<ProductoDTO> lista) {
        if (doc == null) {
            return;
        }
        List<ProductoDTO> anidados = doc.getProductos();
        if (anidados != null && !anidados.isEmpty()) {
            lista.addAll(anidados);
        } else if (doc.getIdProducto() != null) {
            lista.add(doc.toProductoDTO());
        }
    }

    private ProductoDTO resolverProductoValido(List<ProductoDTO> productos, PagoRequest request) {
        boolean servicioExiste = productos.stream()
                .anyMatch(p -> Objects.equals(p.getIdServicio(), request.getIdServicio()));
        if (!servicioExiste) {
            throw new CuentaException("SERVICIO_INEXISTENTE",
                    "El servicio solicitado (" + request.getIdServicio() + ") no existe en el catálogo autorizado",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }

        ProductoDTO producto = productos.stream()
                .filter(p -> Objects.equals(p.getIdProducto(), request.getIdProducto()))
                .findFirst()
                .orElseThrow(() -> new CuentaException("PRODUCTO_INEXISTENTE",
                        "El producto solicitado (" + request.getIdProducto() + ") no existe en el catálogo autorizado",
                        HttpStatus.UNPROCESSABLE_ENTITY));

        if (!Objects.equals(producto.getIdServicio(), request.getIdServicio())) {
            throw new CuentaException("PRODUCTO_SERVICIO_INCOMPATIBLE",
                    String.format("El producto %s no pertenece al servicio %s",
                            request.getIdProducto(), request.getIdServicio()),
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }

        if (Boolean.FALSE.equals(producto.getActivo())) {
            throw new CuentaException("PRODUCTO_INACTIVO",
                    "El producto solicitado no se encuentra disponible ni habilitado para operaciones",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }
        return producto;
    }

    private void validarPrecioYUpc(ProductoDTO producto, PagoRequest request) {
        if (producto.getPrecio() == null || producto.getPrecio().compareTo(BigDecimal.ZERO) <= 0) {
            throw new CuentaException("PRECIO_CATALOGO_INVALIDO",
                    "El catálogo no contiene un precio válido verificable para el producto solicitado",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }

        if (request.getMonto() == null || request.getMonto().compareTo(producto.getPrecio()) != 0) {
            throw new CuentaException("PRECIO_DIFERENTE_CATALOGO",
                    String.format("El importe enviado (%s) no corresponde al precio oficial del catálogo (%s)",
                            request.getMonto(), producto.getPrecio()),
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }

        request.setMonto(producto.getPrecio());
        request.setUpc(TransaccionPersistenceHelper.generarONormalizarUpc10Digitos(request.getUpc()));
    }

    private void validarReferenciaSegunProducto(String referencia, ProductoDTO producto) {
        if (referencia == null || referencia.isBlank()) {
            throw new CuentaException("REFERENCIA_INVALIDA",
                    "La referencia o número telefónico es obligatorio",
                    HttpStatus.BAD_REQUEST);
        }
        String refLimpia = referencia.trim();
        String tipoRef = producto.getTipoReferencia() != null ? producto.getTipoReferencia().trim().toLowerCase() : "a";

        boolean valida = switch (tipoRef) {
            case "t", "telefono" -> PATRON_TELEFONO_10.matcher(refLimpia).matches();
            case "n", "numerica" -> PATRON_NUMERICO.matcher(refLimpia).matches()
                    || PATRON_REFERENCIA_LETRAS_SERVICIO.matcher(refLimpia).matches();
            default -> PATRON_REFERENCIA_ALFANUM.matcher(refLimpia).matches()
                    || PATRON_REFERENCIA_LETRAS_SERVICIO.matcher(refLimpia).matches();
        };

        if (!valida) {
            throw new CuentaException("REFERENCIA_INVALIDA",
                    "La referencia no cumple el formato requerido por el producto (" + tipoRef + ")",
                    HttpStatus.BAD_REQUEST);
        }
    }

    private boolean esTimeout(Exception e) {
        Throwable cause = e;
        while (cause != null) {
            if (cause instanceof SocketTimeoutException || cause instanceof TimeoutException
                    || (cause instanceof FeignException feignException && feignException.status() == 504)) {
                return true;
            }
            cause = cause.getCause();
        }
        return false;
    }

    private boolean esFalloAutenticacionProveedor(Exception e) {
        Throwable cause = e;
        while (cause != null) {
            if (cause instanceof FeignException.Unauthorized || cause instanceof FeignException.Forbidden) {
                return true;
            }
            cause = cause.getCause();
        }
        return false;
    }

    private void completarDetallesYDespacharCorreo(TransaccionFinanciera tx, PagoResponse resp, ProductoDTO producto) {
        completarDetallesSinDespachar(tx, resp, producto);
        if (resp != null) {
            despacharReciboPorCorreoSeguro(tx, resp, resp.getNombreServicio(), resp.getNombreProducto());
        }
    }

    private void completarDetallesSinDespachar(TransaccionFinanciera tx, PagoResponse resp, ProductoDTO producto) {
        if (resp == null) {
            return;
        }
        resp.setNombreServicio(resolverNombreServicio(tx, producto));
        resp.setNombreProducto(resolverNombreProducto(tx, producto));
        if (producto != null && producto.getLegend() != null && !producto.getLegend().isBlank()) {
            resp.setLeyenda(producto.getLegend().trim());
        }
        if (tx != null && tx.getReferencia() != null && (resp.getReferencia() == null || resp.getReferencia().isBlank())) {
            resp.setReferencia(tx.getReferencia());
        }
    }

    private String resolverNombreServicio(TransaccionFinanciera tx, ProductoDTO producto) {
        if (producto != null && producto.getServicio() != null && !producto.getServicio().isBlank()) {
            return producto.getServicio();
        }
        if (tx != null && tx.getIdServicio() != null) {
            return "Servicio " + tx.getIdServicio();
        }
        return "Servicio Comercial";
    }

    private String resolverNombreProducto(TransaccionFinanciera tx, ProductoDTO producto) {
        if (producto != null && producto.getProducto() != null && !producto.getProducto().isBlank()) {
            return producto.getProducto();
        }
        if (tx != null && tx.getIdProducto() != null) {
            return "Producto " + tx.getIdProducto();
        }
        return "Operación de Pago";
    }

    private void despacharReciboPorCorreoSeguro(TransaccionFinanciera tx,
                                                PagoResponse response,
                                                String nombreServicio,
                                                String nombreProducto) {
        if (brevoEmailService == null || response == null || tx == null) {
            return;
        }
        try {
            TransaccionPersistenceHelper.ContactoTitular contacto = persistenceHelper.resolverContactoTitular(tx);
            String correoDestino = response.getCorreoNotificacion();
            if (correoDestino == null || correoDestino.isBlank()) {
                correoDestino = contacto.correo();
            }
            if (correoDestino == null || correoDestino.isBlank()) {
                try {
                    org.springframework.security.core.Authentication auth =
                            org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
                    if (auth != null && auth.getName() != null && !auth.getName().isBlank()
                            && !auth.getName().equalsIgnoreCase("anonymousUser")) {
                        correoDestino = auth.getName().trim();
                    }
                } catch (Exception ignored) {}
            }
            if (correoDestino == null || correoDestino.isBlank()) {
                log.warn("No se despachó comprobante por correo para tx folio={}: no cuenta con correo registrado", tx.getFolio());
                return;
            }
            response.setCorreoNotificacion(correoDestino.trim());

            String nombreUsuario = contacto.nombreCompleto();
            if (nombreUsuario == null || nombreUsuario.isBlank() || NOMBRE_CLIENTE_DEFECTO.equalsIgnoreCase(nombreUsuario.trim())) {
                nombreUsuario = resolverNombreCompleto(null);
            }

            log.info("Despachando recibo digital de transacción (folio={}, estado={}) al correo {} para usuario '{}'",
                    tx.getFolio(), response.getEstado(), correoDestino, nombreUsuario);

            boolean enviado = brevoEmailService.enviarReciboTransaccion(
                    correoDestino.trim(),
                    nombreUsuario,
                    response,
                    nombreServicio,
                    nombreProducto,
                    tx.getReferencia()
            );
            response.setReciboEnviadoPorCorreo(enviado);
            if (enviado) {
                log.info("Comprobante de transacción (folio={}, estado={}) enviado exitosamente a {} vía Brevo",
                        tx.getFolio(), response.getEstado(), correoDestino);
            } else {
                log.warn("Comprobante de transacción (folio={}, estado={}) preparado para {}; proveedor Brevo no completó el despacho",
                        tx.getFolio(), response.getEstado(), correoDestino);
            }
        } catch (Exception e) {
            log.error("Error no bloqueante al despachar comprobante por correo para tx folio={}: {}",
                    tx.getFolio(), e.getMessage(), e);
            response.setReciboEnviadoPorCorreo(false);
        }
    }

    @Override
    public PagoResponse reenviarComprobantePorCorreo(com.proyecto.servicios.model.transacciones.EnviarReciboCorreoRequest request) {
        if (request == null || request.getFolio() == null || request.getFolio().isBlank()) {
            throw new UsuarioException("FOLIO_REQUERIDO", "El folio de la transacción es obligatorio", HttpStatus.BAD_REQUEST);
        }
        String folio = request.getFolio().trim();
        TransaccionFinanciera tx = transaccionRepository.findByFolio(folio)
                .orElseThrow(() -> new CuentaException("TRANSACCION_NO_ENCONTRADA",
                        "No se encontró ninguna transacción con el folio " + folio, HttpStatus.NOT_FOUND));

        PagoResponse response = persistenceHelper.construirPagoResponse(tx);

        ProductoDTO producto = buscarProductoEnCatalogo(tx.getIdProducto());
        completarDetallesSinDespachar(tx, response, producto);

        TransaccionPersistenceHelper.ContactoTitular contacto = persistenceHelper.resolverContactoTitular(tx);
        String correoDestino = (request.getCorreo() != null && !request.getCorreo().isBlank())
                ? request.getCorreo().trim()
                : ((response.getCorreoNotificacion() != null && !response.getCorreoNotificacion().isBlank())
                        ? response.getCorreoNotificacion().trim()
                        : contacto.correo());

        if (correoDestino == null || correoDestino.isBlank()) {
            throw new UsuarioException("CORREO_DESTINO_REQUERIDO",
                    "No existe un correo registrado para esta transacción y no se proporcionó uno alternativo", HttpStatus.BAD_REQUEST);
        }

        response.setCorreoNotificacion(correoDestino);
        String nombreUsuario = contacto.nombreCompleto();

        boolean enviado = false;
        if (brevoEmailService != null) {
            try {
                enviado = brevoEmailService.enviarReciboTransaccion(
                        correoDestino,
                        nombreUsuario,
                        response,
                        response.getNombreServicio(),
                        response.getNombreProducto(),
                        tx.getReferencia()
                );
            } catch (Exception e) {
                log.warn("Error al reenviar comprobante por correo para folio {}: {}", folio, e.getMessage());
            }
        }
        response.setReciboEnviadoPorCorreo(enviado);
        return response;
    }

    private ProductoDTO buscarProductoEnCatalogo(Long idProducto) {
        if (idProducto == null || cacheRepository == null) {
            return null;
        }
        try {
            List<ProductoDTO> productos = obtenerProductosCatalogoValido();
            return productos.stream()
                    .filter(p -> Objects.equals(p.getIdProducto(), idProducto))
                    .findFirst()
                    .orElse(null);
        } catch (Exception e) {
            log.warn("No se pudo consultar el catálogo para idProducto={}: {}", idProducto, e.getMessage());
            return null;
        }
    }

    private String resolverNombreCompleto(com.proyecto.servicios.entity.clientes.PersonaFisica pf) {
        if (pf == null) {
            return NOMBRE_CLIENTE_DEFECTO;
        }
        try {
            return TransaccionPersistenceHelper.construirNombreCompleto(pf);
        } catch (Exception e) {
            return NOMBRE_CLIENTE_DEFECTO;
        }
    }
}
