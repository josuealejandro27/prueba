package com.proyecto.servicios.service.Impl;

import com.proyecto.servicios.entity.clientes.CuentaBancaria;
import com.proyecto.servicios.entity.clientes.PersonaFisica;
import com.proyecto.servicios.entity.clientes.Usuario;
import com.proyecto.servicios.entity.mongo.CatalogoProductosCache;
import com.proyecto.servicios.entity.transacciones.TransaccionFinanciera;
import com.proyecto.servicios.exception.UsuarioException;
import com.proyecto.servicios.model.catalogo.ProductoDTO;
import com.proyecto.servicios.model.historial.ConsultarHistorialRequest;
import com.proyecto.servicios.model.historial.DetalleHistorialRequest;
import com.proyecto.servicios.model.historial.HistorialPaginadoResponse;
import com.proyecto.servicios.model.historial.TransaccionHistorialDTO;
import com.proyecto.servicios.repositorys.clientes.CuentaBancariaRepository;
import com.proyecto.servicios.repositorys.clientes.UsuarioRepository;
import com.proyecto.servicios.repositorys.mongo.CatalogoProductosCacheRepository;
import com.proyecto.servicios.repositorys.transacciones.TransaccionFinancieraRepository;
import com.proyecto.servicios.service.HistorialTransaccionesService;
import jakarta.persistence.criteria.Predicate;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Implementación del servicio de historial interno de compras y pagos.
 * Centraliza la auditoría en PostgreSQL e incorpora protección Anti-IDOR estricta.
 */
@Service
@Slf4j
public class HistorialTransaccionesServiceImpl implements HistorialTransaccionesService {

    private static final String CAMPO_FECHA_CREACION = "fechaCreacion";

    private final UsuarioRepository usuarioRepository;
    private final CuentaBancariaRepository cuentaRepository;
    private final TransaccionFinancieraRepository transaccionRepository;
    private final CatalogoProductosCacheRepository cacheRepository;

    public HistorialTransaccionesServiceImpl(
            UsuarioRepository usuarioRepository,
            CuentaBancariaRepository cuentaRepository,
            TransaccionFinancieraRepository transaccionRepository,
            @Autowired(required = false) CatalogoProductosCacheRepository cacheRepository) {
        this.usuarioRepository = usuarioRepository;
        this.cuentaRepository = cuentaRepository;
        this.transaccionRepository = transaccionRepository;
        this.cacheRepository = cacheRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public HistorialPaginadoResponse consultarHistorial(ConsultarHistorialRequest request) {
        PersonaFisica cliente = obtenerClienteAutenticado();
        log.info("Consultando historial de compras para cliente ID: {}", cliente.getId());

        List<CuentaBancaria> cuentasCliente = cuentaRepository.findByPersonaFisicaId(cliente.getId());
        if (cuentasCliente.isEmpty()) {
            return HistorialPaginadoResponse.builder()
                    .paginaActual(request.getPagina())
                    .totalPaginas(0)
                    .totalElementos(0L)
                    .elementosPorPagina(request.getElementosPorPagina())
                    .transacciones(Collections.emptyList())
                    .build();
        }

        List<Long> targetCuentaIds;
        if (request.getNumeroCuenta() != null && !request.getNumeroCuenta().isBlank()) {
            String cuentaSolicitada = request.getNumeroCuenta().trim();
            Optional<CuentaBancaria> cuentaCoincidente = cuentasCliente.stream()
                    .filter(c -> cuentaSolicitada.equals(c.getNumeroCuenta()))
                    .findFirst();

            if (cuentaCoincidente.isEmpty()) {
                log.warn("Intento Anti-IDOR: cliente ID {} intentó consultar cuenta ajena {}", cliente.getId(), cuentaSolicitada);
                throw new UsuarioException("ACCESO_DENEGADO", "No tiene permisos para consultar transacciones de una cuenta que no le pertenece", HttpStatus.FORBIDDEN);
            }
            targetCuentaIds = List.of(cuentaCoincidente.get().getId());
        } else {
            targetCuentaIds = cuentasCliente.stream().map(CuentaBancaria::getId).toList();
        }

        Specification<TransaccionFinanciera> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(root.get("cuenta").get("id").in(targetCuentaIds));

            if (request.getIdServicio() != null) {
                predicates.add(cb.equal(root.get("idServicio"), request.getIdServicio()));
            }
            if (request.getEstado() != null) {
                predicates.add(cb.equal(root.get("estado"), request.getEstado()));
            }
            if (request.getFechaInicio() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get(CAMPO_FECHA_CREACION), request.getFechaInicio()));
            }
            if (request.getFechaFin() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get(CAMPO_FECHA_CREACION), request.getFechaFin()));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Pageable pageable = PageRequest.of(
                Math.max(0, request.getPagina()),
                Math.max(1, request.getElementosPorPagina()),
                Sort.by(Sort.Direction.DESC, CAMPO_FECHA_CREACION)
        );

        Page<TransaccionFinanciera> page = transaccionRepository.findAll(spec, pageable);
        Map<String, ProductoDTO> mapaProductosCache = cargarMapaProductos();

        List<TransaccionHistorialDTO> dtos = page.getContent().stream()
                .map(tx -> mapearTransaccion(tx, mapaProductosCache))
                .toList();

        return HistorialPaginadoResponse.builder()
                .paginaActual(page.getNumber())
                .totalPaginas(page.getTotalPages())
                .totalElementos(page.getTotalElements())
                .elementosPorPagina(page.getSize())
                .transacciones(dtos)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public TransaccionHistorialDTO consultarDetalle(DetalleHistorialRequest request) {
        PersonaFisica cliente = obtenerClienteAutenticado();
        String folio = request.getFolio().trim();
        log.info("Consultando detalle de transacción folio: {} para cliente ID: {}", folio, cliente.getId());

        TransaccionFinanciera tx = transaccionRepository.findByFolio(folio)
                .orElseThrow(() -> new UsuarioException("TRANSACCION_NO_ENCONTRADA", "Transacción no encontrada con folio: " + folio, HttpStatus.NOT_FOUND));

        if (tx.getCuenta() == null || tx.getCuenta().getPersonaFisica() == null ||
                !tx.getCuenta().getPersonaFisica().getId().equals(cliente.getId())) {
            log.warn("Intento Anti-IDOR: cliente ID {} intentó consultar folio ajeno {}", cliente.getId(), folio);
            throw new UsuarioException("ACCESO_DENEGADO", "No tiene permisos para consultar transacciones ajenas", HttpStatus.FORBIDDEN);
        }

        Map<String, ProductoDTO> mapaProductosCache = cargarMapaProductos();
        return mapearTransaccion(tx, mapaProductosCache);
    }

    private PersonaFisica obtenerClienteAutenticado() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            throw new UsuarioException("NO_AUTENTICADO", "La consulta requiere una sesión autenticada activa", HttpStatus.UNAUTHORIZED);
        }

        String correo = auth.getName();
        Usuario usuario = usuarioRepository.findByCorreoWithCliente(correo)
                .orElseThrow(() -> new UsuarioException("USUARIO_NO_ENCONTRADO", "Usuario no encontrado: " + correo, HttpStatus.UNAUTHORIZED));

        if (usuario.getCliente() == null) {
            throw new UsuarioException("CLIENTE_NO_ASOCIADO", "El usuario autenticado no posee perfil de cliente bancario", HttpStatus.FORBIDDEN);
        }

        return usuario.getCliente();
    }

    private Map<String, ProductoDTO> cargarMapaProductos() {
        if (cacheRepository == null) {
            return Collections.emptyMap();
        }
        try {
            Optional<CatalogoProductosCache> cacheOpt = cacheRepository.findById(CatalogoProductosCache.LLAVE_UNICA);
            if (cacheOpt.isPresent()) {
                List<ProductoDTO> productosSnapshot = cacheOpt.get().getProductos();
                if (productosSnapshot != null && !productosSnapshot.isEmpty()) {
                    return indexarProductos(productosSnapshot);
                }
            }
            List<ProductoDTO> productosDocs = extraerProductosDeDocumentos(cacheRepository.findAll());
            if (!productosDocs.isEmpty()) {
                return indexarProductos(productosDocs);
            }
        } catch (Exception e) {
            log.warn("No fue posible cargar el catálogo en caché para enriquecer el historial: {}", e.getMessage());
        }
        return Collections.emptyMap();
    }

    private List<ProductoDTO> extraerProductosDeDocumentos(List<CatalogoProductosCache> docs) {
        if (docs == null || docs.isEmpty()) {
            return Collections.emptyList();
        }
        List<ProductoDTO> todos = new ArrayList<>();
        for (CatalogoProductosCache doc : docs) {
            agregarProductosDeDocumento(doc, todos);
        }
        return todos;
    }

    private void agregarProductosDeDocumento(CatalogoProductosCache doc, List<ProductoDTO> destino) {
        if (doc == null) {
            return;
        }
        List<ProductoDTO> anidados = doc.getProductos();
        if (anidados != null && !anidados.isEmpty()) {
            destino.addAll(anidados);
        } else if (doc.getIdProducto() != null) {
            destino.add(doc.toProductoDTO());
        }
    }

    private Map<String, ProductoDTO> indexarProductos(List<ProductoDTO> productos) {
        return productos.stream()
                .filter(p -> p.getIdProducto() != null)
                .collect(Collectors.toMap(
                        p -> p.getIdServicio() + "-" + p.getIdProducto(),
                        p -> p,
                        (p1, p2) -> p1
                ));
    }

    private TransaccionHistorialDTO mapearTransaccion(TransaccionFinanciera tx, Map<String, ProductoDTO> mapaProductos) {
        String key = tx.getIdServicio() + "-" + tx.getIdProducto();
        ProductoDTO prod = mapaProductos.get(key);

        String nombreProducto = prod != null && prod.getProducto() != null ? prod.getProducto() : "Producto " + tx.getIdProducto();
        String nombreServicio = prod != null && prod.getServicio() != null ? prod.getServicio() : "Servicio " + tx.getIdServicio();
        String logoUrl = CatalogoProductosCache.resolverUrlLogoOficial(
                tx.getIdServicio(),
                prod != null ? prod.getLogoUrl() : null
        );

        String numCuenta = tx.getCuenta() != null ? tx.getCuenta().getNumeroCuenta() : null;
        String correoCliente = (tx.getCuenta() != null && tx.getCuenta().getPersonaFisica() != null)
                ? tx.getCuenta().getPersonaFisica().getCorreo()
                : null;
        java.time.LocalDateTime fechaResolucion = tx.getFechaActualizacion() != null ? tx.getFechaActualizacion() : tx.getFechaCreacion();
        java.time.LocalDateTime fechaEnvio = tx.getFechaEnvio() != null ? tx.getFechaEnvio() : tx.getFechaCreacion();
        String upcRecibo = TransaccionPersistenceHelper.generarONormalizarUpc10DigitosConSemilla(tx.getUpc(), tx.getFolio());
        String leyendaProducto = (prod != null && prod.getLegend() != null && !prod.getLegend().isBlank())
                ? prod.getLegend().trim()
                : null;

        return TransaccionHistorialDTO.builder()
                .tituloRecibo(TransaccionPersistenceHelper.resolverTituloRecibo(tx.getEstado()))
                .folio(tx.getFolio())
                .idempotencyKey(tx.getIdempotencyKey())
                .numeroCuenta(numCuenta)
                .cuentaCargoEnmascarada(TransaccionPersistenceHelper.enmascararCuenta(numCuenta))
                .monto(tx.getMonto())
                .moneda("MXN")
                .tipoOperacion(tx.getTipoOperacion())
                .estado(tx.getEstado())
                .idServicio(tx.getIdServicio())
                .nombreServicio(nombreServicio)
                .idProducto(tx.getIdProducto())
                .nombreProducto(nombreProducto)
                .logoUrl(logoUrl)
                .referencia(tx.getReferencia())
                .upc(upcRecibo)
                .leyenda(leyendaProducto)
                .autorizacion(TransaccionPersistenceHelper.resolverAutorizacion(tx))
                .folioProveedor(tx.getFolioProveedor())
                .codigoRespuestaProveedor(tx.getCodigoRespuestaProveedor())
                .mensajeProveedor(tx.getMensajeProveedor())
                .respuestaProveedor(tx.getMensajeProveedor())
                .correoNotificacion(correoCliente)
                .reciboEnviadoPorCorreo(correoCliente != null && !correoCliente.isBlank())
                .fechaEnvio(fechaEnvio)
                .fecha(fechaResolucion)
                .fechaCreacion(tx.getFechaCreacion())
                .build();
    }
}

