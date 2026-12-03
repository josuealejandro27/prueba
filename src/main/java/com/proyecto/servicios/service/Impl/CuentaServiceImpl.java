package com.proyecto.servicios.service.Impl;

import com.proyecto.servicios.entity.clientes.CuentaBancaria;
import com.proyecto.servicios.entity.clientes.PersonaFisica;
import com.proyecto.servicios.exception.ClienteException;
import com.proyecto.servicios.exception.CuentaException;
import com.proyecto.servicios.exception.ValidationException;
import com.proyecto.servicios.model.clientes.CuentaResponse;
import com.proyecto.servicios.model.clientes.CuentaSearchRequest;
import com.proyecto.servicios.model.clientes.CuentaUpdateRequest;
import com.proyecto.servicios.repositorys.clientes.CuentaBancariaRepository;
import com.proyecto.servicios.repositorys.clientes.PersonaFisicaRepository;
import com.proyecto.servicios.service.CuentaService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.UUID;

@Service
@Slf4j
public class CuentaServiceImpl implements CuentaService {

    private static final String CODIGO_VALIDACION = "VALIDATION_ERROR";
    private static final String CODIGO_CUENTA = "CUENTA_ERROR";
    private static final String ESTATUS_ACTIVA = "ACTIVA";
    private static final String CAMPO_ESTATUS = "estatus";
    private static final BigDecimal SALDO_INICIAL_DEFECTO = new BigDecimal("500.00");
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final CuentaBancariaRepository cuentaBancariaRepository;
    private final PersonaFisicaRepository personaFisicaRepository;

    public CuentaServiceImpl(CuentaBancariaRepository cuentaBancariaRepository,
                             PersonaFisicaRepository personaFisicaRepository) {
        this.cuentaBancariaRepository = cuentaBancariaRepository;
        this.personaFisicaRepository = personaFisicaRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public CuentaResponse obtenerCuentaPorNumero(String numeroCuenta) {
        log.info("Consultando cuenta con número: {}", numeroCuenta);

        CuentaBancaria cuenta = cuentaBancariaRepository.findByNumeroCuenta(numeroCuenta)
                .orElseThrow(() -> new CuentaException(CODIGO_CUENTA, "Cuenta no encontrada con número: " + numeroCuenta, HttpStatus.NOT_FOUND));

        return mapToResponse(cuenta);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<CuentaResponse> buscarCuentas(CuentaSearchRequest filtros) {
        log.info("Consultando cuentas con filtros - clienteId: {}, activas: {}, estatus: {}",
                filtros.getClienteId(), filtros.getActivas(), filtros.getEstatus());

        Specification<CuentaBancaria> spec = Specification.where(null);

        if (filtros.getClienteId() != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("personaFisica").get("id"), filtros.getClienteId()));
        }

        if (filtros.getEstatus() != null && !filtros.getEstatus().isBlank()) {
            spec = spec.and((root, query, cb) -> cb.equal(cb.upper(root.get(CAMPO_ESTATUS)), filtros.getEstatus().toUpperCase()));
        }

        if (filtros.getActivas() != null) {
            spec = spec.and((root, query, cb) -> Boolean.TRUE.equals(filtros.getActivas())
                    ? cb.equal(cb.upper(root.get(CAMPO_ESTATUS)), ESTATUS_ACTIVA)
                    : cb.notEqual(cb.upper(root.get(CAMPO_ESTATUS)), ESTATUS_ACTIVA));
        }

        return cuentaBancariaRepository.findAll(spec, filtros.aPageable()).map(this::mapToResponse);
    }

    @Override
    @Transactional
    public CuentaResponse actualizarCuenta(String numeroCuenta, CuentaUpdateRequest request) {
        log.info("Actualizando cuenta con número: {}", numeroCuenta);

        CuentaBancaria cuenta = cuentaBancariaRepository.findByNumeroCuenta(numeroCuenta)
                .orElseThrow(() -> new CuentaException(CODIGO_CUENTA, "Cuenta no encontrada con número: " + numeroCuenta, HttpStatus.NOT_FOUND));

        if (request.getEstatus() != null) {
            cuenta.setEstatus(request.getEstatus());
        }

        cuenta = cuentaBancariaRepository.save(cuenta);

        log.info("Cuenta actualizada exitosamente");
        return mapToResponse(cuenta);
    }

    @Override
    @Transactional
    public CuentaResponse eliminarCuenta(String numeroCuenta) {
        log.info("Eliminando o cancelando cuenta con número: {}", numeroCuenta);

        CuentaBancaria cuenta = cuentaBancariaRepository.findByNumeroCuenta(numeroCuenta)
                .orElseThrow(() -> new CuentaException(CODIGO_CUENTA, "Cuenta no encontrada con número: " + numeroCuenta, HttpStatus.NOT_FOUND));

        cuenta.setEstatus("CANCELADA");
        cuenta = cuentaBancariaRepository.save(cuenta);

        log.info("Cuenta cancelada exitosamente con número: {}", numeroCuenta);
        return mapToResponse(cuenta);
    }

    @Override
    @Transactional
    public CuentaResponse crearCuenta(Long clienteId, String numeroCuenta) {
        log.info("Creando cuenta para cliente con ID: {}", clienteId);

        PersonaFisica persona = personaFisicaRepository.findById(clienteId)
                .orElseThrow(() -> new ClienteException("CLIENTE_ERROR",
                        "Cliente no encontrado con ID: " + clienteId, HttpStatus.NOT_FOUND));

        if (!persona.isActivo()) {
            throw new ValidationException(CODIGO_VALIDACION, "No se puede crear cuenta para un cliente inactivo");
        }

        if (numeroCuenta != null && cuentaBancariaRepository.existsByNumeroCuenta(numeroCuenta)) {
            throw new CuentaException(CODIGO_CUENTA, "Ya existe una cuenta con el número: " + numeroCuenta, HttpStatus.CONFLICT);
        }

        CuentaBancaria cuenta = new CuentaBancaria();
        cuenta.setNumeroCuenta(numeroCuenta != null ? numeroCuenta : generarNumeroCuenta());
        cuenta.setSaldo(SALDO_INICIAL_DEFECTO);
        cuenta.setFechaApertura(LocalDateTime.now(Clock.systemDefaultZone()));
        cuenta.setPersonaFisica(persona);
        cuenta.setEstatus(ESTATUS_ACTIVA);

        cuenta = cuentaBancariaRepository.save(cuenta);

        log.info("Cuenta creada exitosamente con número: {}", cuenta.getNumeroCuenta());
        return mapToResponse(cuenta);
    }

    private String generarNumeroCuenta() {
        StringBuilder sb = new StringBuilder(16);
        sb.append(SECURE_RANDOM.nextInt(9) + 1);
        for (int i = 1; i < 16; i++) {
            sb.append(SECURE_RANDOM.nextInt(10));
        }
        return sb.toString();
    }

    private CuentaResponse mapToResponse(CuentaBancaria cuenta) {
        CuentaResponse response = new CuentaResponse();
        response.setId(cuenta.getId());
        response.setNumeroCuenta(cuenta.getNumeroCuenta());
        response.setSaldo(cuenta.getSaldo());
        response.setFechaApertura(cuenta.getFechaApertura());
        response.setEstatus(cuenta.getEstatus());
        response.setClienteId(cuenta.getPersonaFisica().getId());
        response.setNombreCliente(cuenta.getPersonaFisica().getNombre() + " " + cuenta.getPersonaFisica().getApellidoPaterno());
        return response;
    }
}
