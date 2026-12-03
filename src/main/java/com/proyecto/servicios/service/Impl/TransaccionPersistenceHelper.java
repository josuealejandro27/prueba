package com.proyecto.servicios.service.Impl;

import com.proyecto.servicios.entity.clientes.CuentaBancaria;
import com.proyecto.servicios.entity.clientes.PersonaFisica;
import com.proyecto.servicios.entity.clientes.Usuario;
import com.proyecto.servicios.entity.transacciones.TransaccionFinanciera;
import com.proyecto.servicios.enums.EstadoTransaccion;
import com.proyecto.servicios.enums.TipoOperacion;
import com.proyecto.servicios.exception.*;
import com.proyecto.servicios.model.gestopago.GestoPagoTxResponse;
import com.proyecto.servicios.model.transacciones.PagoRequest;
import com.proyecto.servicios.model.transacciones.PagoResponse;
import com.proyecto.servicios.repositorys.clientes.CuentaBancariaRepository;
import com.proyecto.servicios.repositorys.clientes.UsuarioRepository;
import com.proyecto.servicios.repositorys.transacciones.TransaccionFinancieraRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

@Slf4j
@Component
public class TransaccionPersistenceHelper {

    public static final String MARCA_RESERVADA_PRE_ENVIO = "RESERVADA_PRE_ENVIO";
    public static final String MARCA_ENVIADA_PROVEEDOR = "ENVIADA_PROVEEDOR";
    public static final int MAX_INTENTOS_FALLIDOS_PIN = 3;

    private static final Pattern PATRON_BCRYPT = Pattern.compile("^\\$2[aby]\\$\\d{2}\\$.{53}$");
    private static final Pattern PATRON_UPC_10 = Pattern.compile("^(?=.*[A-Za-z])[A-Za-z0-9]{10}$");
    private static final String UPC_LETRAS = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String UPC_ALFANUM = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final CuentaBancariaRepository cuentaRepository;
    private final TransaccionFinancieraRepository transaccionRepository;
    private final UsuarioRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;

    private final Map<String, AtomicInteger> intentosFallidosPinPorCuenta = new ConcurrentHashMap<>();

    @Autowired
    public TransaccionPersistenceHelper(CuentaBancariaRepository cuentaRepository,
                                        TransaccionFinancieraRepository transaccionRepository,
                                        UsuarioRepository usuarioRepository,
                                        PasswordEncoder passwordEncoder) {
        this.cuentaRepository = cuentaRepository;
        this.transaccionRepository = transaccionRepository;
        this.usuarioRepository = usuarioRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional(readOnly = true)
    public Optional<PagoResponse> verificarIdempotencia(String idempotencyKey) {
        return transaccionRepository.findByIdempotencyKey(idempotencyKey)
                .map(tx -> {
                    validarPropiedadCuenta(tx.getCuenta());
                    return construirPagoResponse(tx);
                });
    }

    @Transactional(readOnly = true)
    public Optional<TransaccionFinanciera> buscarPorIdempotenciaValidandoConsistencia(PagoRequest request) {
        Optional<TransaccionFinanciera> opt = transaccionRepository.findByIdempotencyKey(request.getIdempotencyKey());
        if (opt.isPresent()) {
            TransaccionFinanciera existente = opt.get();
            validarPropiedadCuenta(existente.getCuenta());
            validarConsistenciaDatosIdempotencia(existente, request);
        }
        return opt;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public TransaccionFinanciera iniciarYReservarSaldo(PagoRequest request) {
        // 1. Verificar si ya existe la clave de idempotencia antes de adquirir bloqueo
        Optional<TransaccionFinanciera> previaOpt = transaccionRepository.findByIdempotencyKeyForUpdate(request.getIdempotencyKey())
                .or(() -> transaccionRepository.findByIdempotencyKey(request.getIdempotencyKey()));
        if (previaOpt.isPresent()) {
            return manejarTransaccionExistente(previaOpt.get(), request);
        }

        // 2. Bloqueo pesimista de la cuenta bancaria para serializar operaciones concurrentes
        CuentaBancaria cuenta = cuentaRepository.findByNumeroCuentaForUpdate(request.getNumeroCuenta())
                .orElseThrow(() -> new CuentaNoEncontradaException(request.getNumeroCuenta()));

        // 3. Re-verificar idempotencia después de obtener el lock de la cuenta (protección ante carrera con la misma clave)
        Optional<TransaccionFinanciera> postLockOpt = transaccionRepository.findByIdempotencyKeyForUpdate(request.getIdempotencyKey())
                .or(() -> transaccionRepository.findByIdempotencyKey(request.getIdempotencyKey()));
        if (postLockOpt.isPresent()) {
            return manejarTransaccionExistente(postLockOpt.get(), request);
        }

        // 4. Validar propiedad de la cuenta respecto al usuario autenticado en el JWT (Anti-IDOR)
        validarPropiedadCuenta(cuenta);

        // 5. Validar estado del cliente titular y de la cuenta bancaria
        validarEstadoClienteYCuenta(cuenta);

        // 6. Validar PIN con BCrypt y control contra adivinación repetida (antes de tocar el saldo)
        validarPin(cuenta, request.getPin());

        // 7. Validar saldo suficiente (nunca permitir saldo negativo)
        if (request.getMonto() == null || request.getMonto().compareTo(BigDecimal.ZERO) <= 0) {
            throw new CuentaException("MONTO_INVALIDO", "El monto de la operación debe ser mayor a cero", HttpStatus.BAD_REQUEST);
        }
        if (cuenta.getSaldo().compareTo(request.getMonto()) < 0) {
            throw new SaldoInsuficienteException(cuenta.getNumeroCuenta(), cuenta.getSaldo(), request.getMonto());
        }

        // 8. Máquina de estados: INICIADA -> EN_PROCESO con reserva de saldo
        EstadoTransaccion estadoInicial = EstadoTransaccion.INICIADA;
        if (!estadoInicial.puedeTransicionarA(EstadoTransaccion.EN_PROCESO)) {
            throw new IllegalStateException("Transición inválida desde " + estadoInicial);
        }

        BigDecimal nuevoSaldo = cuenta.getSaldo().subtract(request.getMonto());
        if (nuevoSaldo.compareTo(BigDecimal.ZERO) < 0) {
            throw new SaldoInsuficienteException(cuenta.getNumeroCuenta(), cuenta.getSaldo(), request.getMonto());
        }
        cuenta.setSaldo(nuevoSaldo);
        cuentaRepository.save(cuenta);

        String upcFinal = generarONormalizarUpc10Digitos(request.getUpc());
        request.setUpc(upcFinal);

        TransaccionFinanciera tx = TransaccionFinanciera.builder()
                .folio(UUID.randomUUID().toString())
                .idempotencyKey(request.getIdempotencyKey())
                .cuenta(cuenta)
                .monto(request.getMonto())
                .tipoOperacion(TipoOperacion.PAGO_SERVICIO)
                .estado(EstadoTransaccion.EN_PROCESO)
                .idDistribuidor(request.getIdDistribuidor())
                .idServicio(request.getIdServicio())
                .idProducto(request.getIdProducto())
                .referencia(request.getReferencia())
                .upc(upcFinal)
                .codigoRespuestaProveedor(MARCA_RESERVADA_PRE_ENVIO)
                .mensajeProveedor("Reserva de saldo aplicada localmente")
                .build();

        return transaccionRepository.save(tx);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void marcarEnviandoAProveedor(Long txId) {
        TransaccionFinanciera tx = obtenerTransaccionConLock(txId);
        if (tx.getEstado() != EstadoTransaccion.EN_PROCESO) {
            throw new CuentaException("TRANSICION_ESTADO_INVALIDA",
                    "No se puede enviar al proveedor una transacción en estado " + tx.getEstado(),
                    HttpStatus.CONFLICT);
        }
        tx.setFechaEnvio(LocalDateTime.now(Clock.systemDefaultZone()));
        tx.setCodigoRespuestaProveedor(MARCA_ENVIADA_PROVEEDOR);
        tx.setMensajeProveedor("Petición enviada al proveedor externo Gestopago");
        transaccionRepository.save(tx);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public TransaccionFinanciera liquidarExito(Long txId, GestoPagoTxResponse response) {
        TransaccionFinanciera tx = obtenerTransaccionConLock(txId);
        validarTransicionDesdeEnProceso(tx, EstadoTransaccion.EXITOSA);

        tx.setEstado(EstadoTransaccion.EXITOSA);
        tx.setCodigoRespuestaProveedor(response != null && response.getCodigo() != null ? response.getCodigo() : "0");
        tx.setMensajeProveedor(response != null && response.getMensaje() != null ? response.getMensaje() : "TRANSACCION EXITOSA");
        tx.setFolioProveedor(response != null ? response.getFolio() : null);
        return transaccionRepository.save(tx);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public TransaccionFinanciera liquidarRechazo(Long txId, GestoPagoTxResponse response) {
        TransaccionFinanciera tx = obtenerTransaccionConLock(txId);
        validarTransicionDesdeEnProceso(tx, EstadoTransaccion.RECHAZADA);

        // Reversión única y atómica del saldo reservado bajo bloqueo pesimista
        CuentaBancaria cuenta = cuentaRepository.findByNumeroCuentaForUpdate(tx.getCuenta().getNumeroCuenta())
                .orElseThrow(() -> new CuentaNoEncontradaException(tx.getCuenta().getNumeroCuenta()));
        cuenta.setSaldo(cuenta.getSaldo().add(tx.getMonto()));
        cuentaRepository.save(cuenta);

        String codigo = (response != null && response.getCodigo() != null && !response.getCodigo().isBlank())
                ? response.getCodigo()
                : "-1";
        String mensaje = (response != null && response.getMensaje() != null && !response.getMensaje().isBlank())
                ? sanitizarMensajeProveedor(response.getMensaje())
                : "No se pudo completar el pago con el proveedor Gestopago (-1)";

        tx.setEstado(EstadoTransaccion.RECHAZADA);
        tx.setCodigoRespuestaProveedor(codigo);
        tx.setMensajeProveedor(mensaje);
        tx.setFolioProveedor(response != null ? response.getFolio() : null);
        return transaccionRepository.save(tx);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public TransaccionFinanciera marcarTimeout(Long txId, String detalle) {
        TransaccionFinanciera tx = obtenerTransaccionConLock(txId);
        validarTransicionDesdeEnProceso(tx, EstadoTransaccion.TIMEOUT);

        log.warn("Timeout de comunicación con Gestopago para tx {}: {}", tx.getFolio(), detalle);
        tx.setEstado(EstadoTransaccion.TIMEOUT);
        tx.setCodigoRespuestaProveedor("TIMEOUT");
        tx.setMensajeProveedor("Tiempo de espera agotado con el proveedor Gestopago (TIMEOUT)");
        return transaccionRepository.save(tx);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public TransaccionFinanciera revertirPorFallaComunicacion(Long txId, String detalle) {
        TransaccionFinanciera tx = obtenerTransaccionConLock(txId);
        validarTransicionDesdeEnProceso(tx, EstadoTransaccion.RECHAZADA);

        log.error("Fallo de comunicación con Gestopago para tx {}: {}", tx.getFolio(), detalle);
        CuentaBancaria cuenta = cuentaRepository.findByNumeroCuentaForUpdate(tx.getCuenta().getNumeroCuenta())
                .orElseThrow(() -> new CuentaNoEncontradaException(tx.getCuenta().getNumeroCuenta()));
        cuenta.setSaldo(cuenta.getSaldo().add(tx.getMonto()));
        cuentaRepository.save(cuenta);

        tx.setEstado(EstadoTransaccion.RECHAZADA);
        tx.setCodigoRespuestaProveedor("-1");
        tx.setMensajeProveedor("No se pudo completar el pago con el proveedor Gestopago (-1)");
        return transaccionRepository.save(tx);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public TransaccionFinanciera registrarTransaccionRechazadaPorSaldo(PagoRequest request, String detalleError) {
        CuentaBancaria cuenta = cuentaRepository.findByNumeroCuenta(request.getNumeroCuenta())
                .orElse(null);

        String upcFinal = generarONormalizarUpc10Digitos(request.getUpc());
        String mensaje = "Saldo insuficiente en la cuenta bancaria (-1)";

        TransaccionFinanciera tx = TransaccionFinanciera.builder()
                .folio(UUID.randomUUID().toString())
                .idempotencyKey(request.getIdempotencyKey())
                .cuenta(cuenta)
                .monto(request.getMonto() != null ? request.getMonto() : BigDecimal.ZERO)
                .tipoOperacion(TipoOperacion.PAGO_SERVICIO)
                .estado(EstadoTransaccion.RECHAZADA)
                .idDistribuidor(request.getIdDistribuidor())
                .idServicio(request.getIdServicio())
                .idProducto(request.getIdProducto())
                .referencia(request.getReferencia())
                .upc(upcFinal)
                .codigoRespuestaProveedor("-1")
                .mensajeProveedor(mensaje)
                .fechaCreacion(LocalDateTime.now(Clock.systemDefaultZone()))
                .fechaActualizacion(LocalDateTime.now(Clock.systemDefaultZone()))
                .build();

        return transaccionRepository.save(tx);
    }

    public static String sanitizarMensajeProveedor(String mensaje) {
        if (mensaje == null || mensaje.isBlank()) {
            return "No se pudo completar el pago con el proveedor Gestopago (-1)";
        }
        String limpio = mensaje.trim();
        int idx = limpio.indexOf("(-1)");
        if (idx != -1) {
            return limpio.substring(0, idx + 4).trim();
        }
        int pos = limpio.indexOf(": [");
        if (pos != -1) {
            limpio = limpio.substring(0, pos).trim();
        }
        int httpIdx = limpio.indexOf("http");
        if (httpIdx != -1) {
            int colonIdx = limpio.lastIndexOf(":", httpIdx);
            if (colonIdx != -1) {
                limpio = limpio.substring(0, colonIdx).trim();
            } else {
                return "No se pudo completar el pago con el proveedor Gestopago (-1)";
            }
        }
        if (limpio.endsWith(":")) {
            limpio = limpio.substring(0, limpio.length() - 1).trim();
        }
        return limpio.isEmpty() ? "No se pudo completar el pago con el proveedor Gestopago (-1)" : limpio;
    }

    /**
     * Recupera transacciones huérfanas que quedaron en estado {@code EN_PROCESO} o {@code INICIADA}
     * tras una interrupción o caída de la aplicación entre fases:
     * <ul>
     *   <li>Si la caída ocurrió <b>antes</b> del envío HTTP ({@code RESERVADA_PRE_ENVIO}),
     *       existe certeza técnica de que el proveedor no procesó el cobro: se reembolsa el saldo
     *       y la transacción pasa a {@code REVERTIDA}.</li>
     *   <li>Si la caída ocurrió <b>después</b> de iniciar el envío HTTP ({@code ENVIADA_PROVEEDOR}),
     *       el resultado es incierto: NO se devuelve el saldo automáticamente y la transacción pasa
     *       a {@code TIMEOUT} para conciliación.</li>
     * </ul>
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int recuperarTransaccionesPendientes(LocalDateTime umbral) {
        List<TransaccionFinanciera> pendientes = transaccionRepository.findPendientesPorEstadoYUmbral(
                EstadoTransaccion.EN_PROCESO, umbral);
        int procesadas = 0;

        for (TransaccionFinanciera candidata : pendientes) {
            TransaccionFinanciera tx = obtenerTransaccionConLock(candidata.getId());
            if (tx.getEstado() != EstadoTransaccion.EN_PROCESO) {
                continue;
            }

            if (MARCA_RESERVADA_PRE_ENVIO.equals(tx.getCodigoRespuestaProveedor())) {
                CuentaBancaria cuenta = cuentaRepository.findByNumeroCuentaForUpdate(tx.getCuenta().getNumeroCuenta())
                        .orElseThrow(() -> new CuentaNoEncontradaException(tx.getCuenta().getNumeroCuenta()));
                cuenta.setSaldo(cuenta.getSaldo().add(tx.getMonto()));
                cuentaRepository.save(cuenta);

                tx.setEstado(EstadoTransaccion.REVERTIDA);
                tx.setCodigoRespuestaProveedor("REV_PRE_ENVIO");
                tx.setMensajeProveedor("Transacción revertida por recuperación: fallo previo al envío al proveedor");
                transaccionRepository.save(tx);
                log.warn("Recuperación financiera: tx folio={} revertida con reembolso por caída pre-envío", tx.getFolio());
            } else {
                tx.setEstado(EstadoTransaccion.TIMEOUT);
                tx.setCodigoRespuestaProveedor("TIMEOUT_RECUP");
                tx.setMensajeProveedor("Transacción puesta en custodia para conciliación tras interrupción posterior al envío");
                transaccionRepository.save(tx);
                log.warn("Recuperación financiera: tx folio={} marcada en TIMEOUT sin reembolso por resultado incierto", tx.getFolio());
            }
            procesadas++;
        }
        return procesadas;
    }

    /**
     * Concilia de forma controlada una transacción que se encontraba en estado {@code TIMEOUT}.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public TransaccionFinanciera conciliarTransaccionEnCustodia(Long txId,
                                                                boolean confirmadaExitosaEnProveedor,
                                                                String folioProveedor,
                                                                String motivoAuditoria) {
        TransaccionFinanciera tx = obtenerTransaccionConLock(txId);
        if (tx.getEstado() != EstadoTransaccion.TIMEOUT) {
            throw new CuentaException("CONCILIACION_ESTADO_INVALIDO",
                    "Solo se pueden conciliar transacciones en estado TIMEOUT (actual: " + tx.getEstado() + ")",
                    HttpStatus.CONFLICT);
        }

        if (confirmadaExitosaEnProveedor) {
            if (!tx.getEstado().puedeTransicionarA(EstadoTransaccion.EXITOSA)) {
                throw new IllegalStateException("Transición no permitida de TIMEOUT a EXITOSA");
            }
            tx.setEstado(EstadoTransaccion.EXITOSA);
            tx.setCodigoRespuestaProveedor("01");
            tx.setFolioProveedor(folioProveedor);
            tx.setMensajeProveedor("Conciliada como EXITOSA: " + motivoAuditoria);
        } else {
            if (!tx.getEstado().puedeTransicionarA(EstadoTransaccion.REVERTIDA)) {
                throw new IllegalStateException("Transición no permitida de TIMEOUT a REVERTIDA");
            }
            CuentaBancaria cuenta = cuentaRepository.findByNumeroCuentaForUpdate(tx.getCuenta().getNumeroCuenta())
                    .orElseThrow(() -> new CuentaNoEncontradaException(tx.getCuenta().getNumeroCuenta()));
            cuenta.setSaldo(cuenta.getSaldo().add(tx.getMonto()));
            cuentaRepository.save(cuenta);

            tx.setEstado(EstadoTransaccion.REVERTIDA);
            tx.setCodigoRespuestaProveedor("REV_CONCILIACION");
            tx.setMensajeProveedor("Conciliada como REVERTIDA con restitución de saldo: " + motivoAuditoria);
        }
        return transaccionRepository.save(tx);
    }

    public record ContactoTitular(String correo, String nombreCompleto) {}

    public ContactoTitular resolverContactoTitular(TransaccionFinanciera tx) {
        String correo = null;
        String nombre = null;

        String numCuenta = (tx != null && tx.getCuenta() != null) ? tx.getCuenta().getNumeroCuenta() : null;
        if (numCuenta != null && !numCuenta.isBlank()) {
            try {
                Optional<CuentaBancaria> cOpt = cuentaRepository.findByNumeroCuentaWithPersonaFisica(numCuenta);
                if (cOpt.isPresent() && cOpt.get().getPersonaFisica() != null) {
                    PersonaFisica pf = cOpt.get().getPersonaFisica();
                    correo = pf.getCorreo();
                    nombre = construirNombreCompleto(pf);
                }
            } catch (Exception e) {
                log.warn("No se pudo cargar PersonaFisica para cuenta {}: {}", numCuenta, e.getMessage());
            }
        }

        if (correo == null || correo.isBlank()) {
            try {
                Authentication auth = SecurityContextHolder.getContext().getAuthentication();
                if (auth != null && auth.getName() != null && !auth.getName().isBlank()
                        && !"anonymousUser".equalsIgnoreCase(auth.getName())) {
                    correo = auth.getName().trim();
                }
            } catch (Exception ignored) {}
        }

        if ((nombre == null || nombre.isBlank() || "Estimado Cliente".equalsIgnoreCase(nombre.trim()))
                && correo != null && !correo.isBlank()) {
            try {
                Optional<Usuario> uOpt = usuarioRepository.findByCorreoWithCliente(correo);
                if (uOpt.isPresent() && uOpt.get().getCliente() != null) {
                    nombre = construirNombreCompleto(uOpt.get().getCliente());
                }
            } catch (Exception ignored) {}
        }

        if (nombre == null || nombre.isBlank()) {
            nombre = "Estimado Cliente";
        }

        return new ContactoTitular(correo, nombre);
    }

    public static String construirNombreCompleto(PersonaFisica pf) {
        if (pf == null) {
            return "Estimado Cliente";
        }
        try {
            StringBuilder sb = new StringBuilder();
            if (pf.getNombre() != null && !pf.getNombre().isBlank()) sb.append(pf.getNombre().trim());
            if (pf.getSegundoNombre() != null && !pf.getSegundoNombre().isBlank()) sb.append(" ").append(pf.getSegundoNombre().trim());
            if (pf.getApellidoPaterno() != null && !pf.getApellidoPaterno().isBlank()) sb.append(" ").append(pf.getApellidoPaterno().trim());
            if (pf.getApellidoMaterno() != null && !pf.getApellidoMaterno().isBlank()) sb.append(" ").append(pf.getApellidoMaterno().trim());
            String res = sb.toString().trim();
            return res.isEmpty() ? "Estimado Cliente" : res;
        } catch (Exception e) {
            return "Estimado Cliente";
        }
    }

    public PagoResponse construirPagoResponse(TransaccionFinanciera tx) {
        String numCuenta = tx.getCuenta() != null ? tx.getCuenta().getNumeroCuenta() : null;
        BigDecimal saldoRestante = numCuenta != null
                ? cuentaRepository.findByNumeroCuenta(numCuenta)
                    .map(CuentaBancaria::getSaldo)
                    .orElse(BigDecimal.ZERO)
                : BigDecimal.ZERO;

        LocalDateTime fechaResolucion = tx.getFechaActualizacion() != null ? tx.getFechaActualizacion() : tx.getFechaCreacion();
        LocalDateTime fechaEnvio = tx.getFechaEnvio() != null ? tx.getFechaEnvio() : tx.getFechaCreacion();
        String upcSeguro = generarONormalizarUpc10DigitosConSemilla(tx.getUpc(), tx.getFolio());
        ContactoTitular contacto = resolverContactoTitular(tx);

        return PagoResponse.builder()
                .tituloRecibo(resolverTituloRecibo(tx.getEstado()))
                .folio(tx.getFolio())
                .idempotencyKey(tx.getIdempotencyKey())
                .numeroCuenta(numCuenta)
                .cuentaCargoEnmascarada(enmascararCuenta(numCuenta))
                .monto(tx.getMonto())
                .moneda("MXN")
                .estado(tx.getEstado())
                .upc(upcSeguro)
                .autorizacion(resolverAutorizacion(tx))
                .referencia(tx.getReferencia())
                .correoNotificacion(contacto.correo())
                .codigoRespuestaProveedor(tx.getCodigoRespuestaProveedor())
                .mensajeProveedor(tx.getMensajeProveedor())
                .respuestaProveedor(tx.getMensajeProveedor())
                .folioProveedor(tx.getFolioProveedor())
                .saldoRestante(saldoRestante)
                .fechaEnvio(fechaEnvio)
                .fecha(fechaResolucion)
                .fechaTransaccion(fechaResolucion)
                .build();
    }

    /**
     * Garantiza que el código UPC sea una cadena alfanumérica aleatoria de exactamente 10 caracteres (nunca solo números).
     */
    public static String generarONormalizarUpc10Digitos(String upc) {
        if (upc != null && PATRON_UPC_10.matcher(upc.trim()).matches()) {
            return upc.trim().toUpperCase(java.util.Locale.ROOT);
        }
        return construirUpcAlfanumerico10(SECURE_RANDOM);
    }

    /**
     * Garantiza un código UPC alfanumérico de 10 caracteres, determinista por semilla si el registro previo no tenía letras.
     */
    public static String generarONormalizarUpc10DigitosConSemilla(String upc, String semilla) {
        if (upc != null && PATRON_UPC_10.matcher(upc.trim()).matches()) {
            return upc.trim().toUpperCase(java.util.Locale.ROOT);
        }
        if (semilla != null && !semilla.isBlank()) {
            return construirUpcAlfanumerico10(new java.util.Random(semilla.trim().hashCode()));
        }
        return generarONormalizarUpc10Digitos(null);
    }

    private static String construirUpcAlfanumerico10(java.util.Random rng) {
        char[] chars = new char[10];
        for (int i = 0; i < 5; i++) {
            chars[i] = UPC_LETRAS.charAt(rng.nextInt(UPC_LETRAS.length()));
        }
        for (int i = 5; i < 10; i++) {
            chars[i] = UPC_ALFANUM.charAt(rng.nextInt(UPC_ALFANUM.length()));
        }
        for (int i = 9; i > 1; i--) {
            int j = 1 + rng.nextInt(i);
            char tmp = chars[i];
            chars[i] = chars[j];
            chars[j] = tmp;
        }
        return new String(chars);
    }

    /**
     * Enmascara el número de cuenta dejando visibles únicamente los últimos 4 dígitos.
     */
    public static String enmascararCuenta(String numeroCuenta) {
        if (numeroCuenta == null || numeroCuenta.isBlank()) {
            return null;
        }
        String limpia = numeroCuenta.trim();
        if (limpia.length() <= 4) {
            return limpia;
        }
        return "*".repeat(limpia.length() - 4) + limpia.substring(limpia.length() - 4);
    }

    /**
     * Resuelve el valor de autorización para el recibo:
     * folio de autorización en éxito, o código de proveedor ("-1") en rechazo/error.
     */
    public static String resolverAutorizacion(TransaccionFinanciera tx) {
        if (tx == null) {
            return "-1";
        }
        if (tx.getEstado() == EstadoTransaccion.EXITOSA
                && tx.getFolioProveedor() != null && !tx.getFolioProveedor().isBlank()) {
            return tx.getFolioProveedor().trim();
        }
        if (tx.getCodigoRespuestaProveedor() != null && !tx.getCodigoRespuestaProveedor().isBlank()) {
            return tx.getCodigoRespuestaProveedor().trim();
        }
        return "-1";
    }

    /**
     * Resuelve el título de cabecera del recibo según el estado de la transacción.
     */
    public static String resolverTituloRecibo(EstadoTransaccion estado) {
        if (estado == null) {
            return "PAGO EN PROCESO";
        }
        return switch (estado) {
            case EXITOSA -> "PAGO EXITOSO";
            case RECHAZADA -> "PAGO RECHAZADO";
            case TIMEOUT -> "PAGO EN CUSTODIA";
            case REVERTIDA -> "PAGO REVERTIDO";
            default -> "PAGO EN PROCESO";
        };
    }

    public void validarPropiedadCuenta(CuentaBancaria cuenta) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth.getPrincipal() == null
                || "anonymousUser".equals(String.valueOf(auth.getPrincipal()))) {
            throw new AccessDeniedException("Se requiere autenticación JWT válida para operar");
        }

        String correoAutenticado = auth.getName();
        if (correoAutenticado == null || correoAutenticado.isBlank()) {
            throw new AccessDeniedException("Identidad de usuario no disponible en el contexto de seguridad");
        }

        if (cuenta == null || cuenta.getPersonaFisica() == null) {
            throw new AccessDeniedException("La cuenta bancaria no tiene un titular válido asignado");
        }

        PersonaFisica titular = cuenta.getPersonaFisica();
        boolean coincideCorreoCliente = titular.getCorreo() != null
                && titular.getCorreo().equalsIgnoreCase(correoAutenticado.trim());

        boolean coincideCorreoUsuario = false;
        if (!coincideCorreoCliente && titular.getId() != null) {
            coincideCorreoUsuario = usuarioRepository.findByClienteId(titular.getId())
                    .map(u -> u.getCorreo() != null && u.getCorreo().equalsIgnoreCase(correoAutenticado.trim()))
                    .orElse(false);
        }

        if (!coincideCorreoCliente && !coincideCorreoUsuario) {
            log.warn("Alerta de seguridad (IDOR bloqueado): el usuario '{}' intentó acceder a la cuenta '{}'",
                    correoAutenticado, cuenta.getNumeroCuenta());
            throw new AccessDeniedException("No tiene autorización para operar o consultar recursos de otra cuenta bancaria");
        }
    }

    private TransaccionFinanciera manejarTransaccionExistente(TransaccionFinanciera existente, PagoRequest request) {
        validarPropiedadCuenta(existente.getCuenta());
        validarConsistenciaDatosIdempotencia(existente, request);

        EstadoTransaccion estado = existente.getEstado();
        if (estado == EstadoTransaccion.EN_PROCESO || estado == EstadoTransaccion.INICIADA) {
            throw new TransaccionIdempotenciaException(request.getIdempotencyKey());
        }
        if (estado == EstadoTransaccion.REVERTIDA) {
            throw new CuentaException("TRANSACCION_REVERTIDA",
                    "La clave de idempotencia pertenece a una operación revertida y no puede reutilizarse",
                    HttpStatus.CONFLICT);
        }
        log.info("Idempotencia aplicada para key={} en estado={}. Se retorna resultado original sin alterar saldo.",
                request.getIdempotencyKey(), estado);
        return existente;
    }

    public void validarConsistenciaDatosIdempotencia(TransaccionFinanciera existente, PagoRequest request) {
        String cuentaExistente = existente.getCuenta() != null ? existente.getCuenta().getNumeroCuenta() : null;
        boolean mismaCuenta = Objects.equals(cuentaExistente, request.getNumeroCuenta());
        boolean mismoMonto = existente.getMonto() != null && request.getMonto() != null
                && existente.getMonto().compareTo(request.getMonto()) == 0;
        boolean mismoServicio = Objects.equals(existente.getIdServicio(), request.getIdServicio());
        boolean mismoProducto = Objects.equals(existente.getIdProducto(), request.getIdProducto());
        boolean mismaReferencia = Objects.equals(existente.getReferencia(), request.getReferencia());

        if (!mismaCuenta || !mismoMonto || !mismoServicio || !mismoProducto || !mismaReferencia) {
            throw new CuentaException(
                    "IDEMPOTENCIA_CONFLICTO_DATOS",
                    "La clave de idempotencia ya fue utilizada con parámetros de transacción distintos",
                    HttpStatus.CONFLICT
            );
        }
    }

    private void validarEstadoClienteYCuenta(CuentaBancaria cuenta) {
        PersonaFisica cliente = cuenta.getPersonaFisica();
        if (cliente == null) {
            throw new CuentaNoEncontradaException(cuenta.getNumeroCuenta());
        }
        if (!cliente.isActivo()) {
            throw new CuentaException("CLIENTE_INACTIVO",
                    "El cliente titular de la cuenta se encuentra inactivo",
                    HttpStatus.FORBIDDEN);
        }
        if (cliente.isLoginBloqueado()) {
            throw new CuentaException("CLIENTE_BLOQUEADO",
                    "El cliente titular tiene el acceso bloqueado",
                    HttpStatus.FORBIDDEN);
        }
        if (cliente.isCuentaBloqueada()) {
            throw new CuentaException("CUENTA_BLOQUEADA",
                    "La cuenta del cliente se encuentra bloqueada para operaciones financieras",
                    HttpStatus.FORBIDDEN);
        }
        if (!"ACTIVA".equalsIgnoreCase(cuenta.getEstatus())) {
            throw new CuentaInactivaException(cuenta.getNumeroCuenta(), cuenta.getEstatus());
        }
    }

    private void validarPin(CuentaBancaria cuenta, String pinIngresado) {
        String numCuenta = cuenta.getNumeroCuenta();
        AtomicInteger contadorIntentos = intentosFallidosPinPorCuenta.computeIfAbsent(numCuenta, k -> new AtomicInteger(0));
        if (contadorIntentos.get() >= MAX_INTENTOS_FALLIDOS_PIN) {
            throw new CuentaException("CUENTA_BLOQUEADA_PIN",
                    "Operación rechazada: la cuenta ha sido bloqueada por exceder el límite de intentos fallidos de PIN",
                    HttpStatus.FORBIDDEN);
        }

        if (pinIngresado == null || pinIngresado.isBlank() || "0000".equals(pinIngresado.trim())) {
            registrarFalloPin(cuenta, contadorIntentos);
            throw new PinInvalidoException();
        }

        if (cuenta.getPersonaFisica() == null || cuenta.getPersonaFisica().getId() == null) {
            throw new PinInvalidoException();
        }

        Optional<Usuario> usuarioOpt = usuarioRepository.findByClienteId(cuenta.getPersonaFisica().getId());
        if (usuarioOpt.isEmpty()) {
            log.warn("Operación rechazada: el cliente id={} no posee un registro de usuario/PIN configurado",
                    cuenta.getPersonaFisica().getId());
            throw new PinInvalidoException();
        }

        Usuario usuario = usuarioOpt.get();
        if (!usuario.isActivo()) {
            throw new CuentaException("USUARIO_INACTIVO",
                    "El usuario asociado a la cuenta bancaria se encuentra inactivo",
                    HttpStatus.FORBIDDEN);
        }

        String hashAlmacenado = usuario.getPassword();
        if (hashAlmacenado == null || hashAlmacenado.isBlank() || !PATRON_BCRYPT.matcher(hashAlmacenado).matches()) {
            log.error("El usuario id={} no tiene un hash BCrypt válido configurado", usuario.getId());
            throw new PinInvalidoException();
        }

        if (!passwordEncoder.matches(pinIngresado, hashAlmacenado)) {
            int fallos = registrarFalloPin(cuenta, contadorIntentos);
            if (fallos >= MAX_INTENTOS_FALLIDOS_PIN) {
                throw new CuentaException("CUENTA_BLOQUEADA_PIN",
                        "Operación rechazada: la cuenta ha sido bloqueada por exceder el límite de intentos fallidos de PIN",
                        HttpStatus.FORBIDDEN);
            }
            throw new PinInvalidoException();
        }

        intentosFallidosPinPorCuenta.remove(numCuenta);
    }

    private int registrarFalloPin(CuentaBancaria cuenta, AtomicInteger contadorIntentos) {
        int fallos = contadorIntentos.incrementAndGet();
        log.warn("Intento fallido de PIN ({}/{}) en cuenta={}", fallos, MAX_INTENTOS_FALLIDOS_PIN, cuenta.getNumeroCuenta());
        return fallos;
    }

    public void reiniciarIntentosPin(String numeroCuenta) {
        if (numeroCuenta != null) {
            intentosFallidosPinPorCuenta.remove(numeroCuenta);
        }
    }

    private TransaccionFinanciera obtenerTransaccionConLock(Long txId) {
        return transaccionRepository.findByIdForUpdate(txId)
                .or(() -> transaccionRepository.findById(txId))
                .orElseThrow(() -> new CuentaNoEncontradaException("Transacción no encontrada con ID: " + txId));
    }

    private void validarTransicionDesdeEnProceso(TransaccionFinanciera tx, EstadoTransaccion destino) {
        if (tx.getEstado() != EstadoTransaccion.EN_PROCESO || !tx.getEstado().puedeTransicionarA(destino)) {
            throw new CuentaException(
                    "TRANSICION_ESTADO_INVALIDA",
                    String.format("Transición de estado inválida para la transacción %s: %s -> %s",
                            tx.getFolio(), tx.getEstado(), destino),
                    HttpStatus.CONFLICT
            );
        }
    }
}
