package com.proyecto.servicios.model;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.proyecto.servicios.model.clientes.UsuarioCreateRequest;
import com.proyecto.servicios.model.clientes.UsuarioIdRequest;
import com.proyecto.servicios.model.clientes.UsuarioSearchRequest;
import com.proyecto.servicios.model.clientes.UsuarioUpdateRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifica las restricciones de Bean Validation de los DTO de entrada de usuarios.
 */
class UsuarioDtoValidationTest {

    private static Validator validator;

    @BeforeAll
    static void setUp() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            validator = factory.getValidator();
        }
    }

    private Set<String> camposInvalidos(Object dto) {
        return validator.validate(dto).stream()
                .map(ConstraintViolation<Object>::getPropertyPath)
                .map(Object::toString)
                .collect(Collectors.toSet());
    }

    // ---------- UsuarioCreateRequest ----------

    @Test
    void crearRequest_DatosValidos_NoTieneViolaciones() {
        UsuarioCreateRequest request = new UsuarioCreateRequest();
        request.setClienteId(1L);
        request.setCorreo("juan@email.com");
        request.setPassword("Password123!");

        assertTrue(validator.validate(request).isEmpty());
    }

    @Test
    void crearRequest_CamposObligatoriosFaltantes_MarcaLosTres() {
        Set<String> campos = camposInvalidos(new UsuarioCreateRequest());

        assertTrue(campos.contains("clienteId"));
        assertTrue(campos.contains("correo"));
        assertTrue(campos.contains("password"));
    }

    @Test
    void crearRequest_CorreoInvalido_MarcaCorreo() {
        UsuarioCreateRequest request = new UsuarioCreateRequest();
        request.setClienteId(1L);
        request.setCorreo("no-es-un-correo");
        request.setPassword("Password123!");

        assertTrue(camposInvalidos(request).contains("correo"));
    }

    @Test
    void crearRequest_PasswordDebil_MarcaPassword() {
        UsuarioCreateRequest request = new UsuarioCreateRequest();
        request.setClienteId(1L);
        request.setCorreo("juan@email.com");
        request.setPassword("weak");

        assertTrue(camposInvalidos(request).contains("password"));
    }

    @Test
    void crearRequest_ClienteNegativo_MarcaClienteId() {
        UsuarioCreateRequest request = new UsuarioCreateRequest();
        request.setClienteId(-1L);
        request.setCorreo("juan@email.com");
        request.setPassword("Password123!");

        assertTrue(camposInvalidos(request).contains("clienteId"));
    }

    // ---------- UsuarioUpdateRequest ----------

    @Test
    void updateRequest_SoloId_NoTieneViolaciones() {
        UsuarioUpdateRequest request = new UsuarioUpdateRequest();
        request.setId(1L);

        assertTrue(validator.validate(request).isEmpty());
    }

    @Test
    void updateRequest_IdNulo_MarcaId() {
        Set<String> campos = camposInvalidos(new UsuarioUpdateRequest());

        assertTrue(campos.contains("id"));
    }

    @Test
    void updateRequest_PasswordDebil_MarcaPassword() {
        UsuarioUpdateRequest request = new UsuarioUpdateRequest();
        request.setId(1L);
        request.setPassword("weak");

        assertTrue(camposInvalidos(request).contains("password"));
    }

    // ---------- UsuarioSearchRequest ----------

    @Test
    void searchRequest_Vacio_NoTieneViolaciones() {
        assertTrue(validator.validate(new UsuarioSearchRequest()).isEmpty());
    }

    @Test
    void searchRequest_CorreoParcialEsValido() {
        UsuarioSearchRequest request = new UsuarioSearchRequest();
        request.setCorreo("juan");

        assertTrue(validator.validate(request).isEmpty());
    }

    @Test
    void searchRequest_CorreoDemasiadoLargo_MarcaCorreo() {
        UsuarioSearchRequest request = new UsuarioSearchRequest();
        request.setCorreo("a".repeat(101));

        assertTrue(camposInvalidos(request).contains("correo"));
    }

    // ---------- UsuarioIdRequest ----------

    @Test
    void idRequest_DatosValidos_NoTieneViolaciones() {
        UsuarioIdRequest request = new UsuarioIdRequest();
        request.setId(5L);

        assertTrue(validator.validate(request).isEmpty());
    }

    @Test
    void idRequest_IdNulo_MarcaId() {
        assertTrue(camposInvalidos(new UsuarioIdRequest()).contains("id"));
    }

    // ---------- Protección de campos controlados por el servidor ----------

    @Test
    void dtosDeEntrada_NoDeclaranCamposControladosPorElServidor() {
        for (String campo : new String[]{"id", "activo", "fechaCreacion", "fechaActualizacion", "cliente"}) {
            assertFalse(declaraCampo(UsuarioCreateRequest.class, campo),
                    "UsuarioCreateRequest no debe declarar el campo protegido: " + campo);
        }
        for (String campo : new String[]{"clienteId", "activo", "fechaCreacion", "fechaActualizacion", "cliente"}) {
            assertFalse(declaraCampo(UsuarioUpdateRequest.class, campo),
                    "UsuarioUpdateRequest no debe declarar el campo protegido: " + campo);
        }
    }

    @Test
    void crearRequest_IgnoraPropiedadesControladasPorElServidorEnElJson() throws Exception {
        // Spring Boot desactiva FAIL_ON_UNKNOWN_PROPERTIES: las propiedades extra se ignoran.
        ObjectMapper mapper = new ObjectMapper();
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

        UsuarioCreateRequest request = mapper.readValue(
                "{\"clienteId\":1,\"correo\":\"juan@email.com\",\"password\":\"Password123!\","
                        + "\"id\":99,\"activo\":false,"
                        + "\"fechaCreacion\":\"2000-01-01T00:00:00\",\"fechaActualizacion\":\"2000-01-01T00:00:00\"}",
                UsuarioCreateRequest.class);

        assertEquals(1L, request.getClienteId());
        assertEquals("juan@email.com", request.getCorreo());
        assertEquals("Password123!", request.getPassword());
        assertTrue(validator.validate(request).isEmpty());
    }

    private static boolean declaraCampo(Class<?> tipo, String nombre) {
        return java.util.Arrays.stream(tipo.getDeclaredFields())
                .anyMatch(f -> f.getName().equals(nombre));
    }

    // ---------- Validaciones estrictas de ClienteRequest (nombres 3-52 solo letras, números puros, correos Outlook/Gmail) ----------

    private com.proyecto.servicios.model.clientes.ClienteRequest clienteValidoBase() {
        com.proyecto.servicios.model.clientes.ClienteRequest req = new com.proyecto.servicios.model.clientes.ClienteRequest();
        req.setNombre("Josue");
        req.setApellidoPaterno("Hernandez");
        req.setApellidoMaterno("Martinez");
        req.setFechaNacimiento(java.sql.Date.valueOf("1998-05-15"));
        req.setCurp("HEMJ980515HDFRRL09");
        req.setRfc("HEMJ980515AB1");
        req.setGeneroId(1L);
        req.setNacionalidadId(1L);
        req.setEstadoCivilId(1L);
        req.setCorreo("josue.prueba@outlook.com");
        req.setLada((short) 52);
        req.setNumeroTelefono(5512345678L);
        req.setCalle("Av Reforma");
        req.setNoExterior((short) 100);
        req.setColonia("Juarez");
        req.setMunicipio("Cuauhtemoc");
        req.setEstado("Ciudad de Mexico");
        req.setCp(12345);
        req.setPais("Mexico");
        req.setOcupacion("Ingeniero de Software");
        req.setEmpresa("Tecnologia SA");
        req.setIngresoMensual(new java.math.BigDecimal("25000.00"));
        req.setSaldoInicial(new java.math.BigDecimal("1000.00"));
        req.setPassword("Password123!");
        return req;
    }

    @Test
    void clienteRequest_ConCorreoOutlookYDatosValidos_NoTieneViolaciones() {
        com.proyecto.servicios.model.clientes.ClienteRequest req = clienteValidoBase();
        assertTrue(validator.validate(req).isEmpty());
    }

    @Test
    void clienteRequest_NombreYApellidosMenoresA3OMayoresA52OConNumeros_SonRechazados() {
        com.proyecto.servicios.model.clientes.ClienteRequest reqCorto = clienteValidoBase();
        reqCorto.setNombre("Jo"); // 2 caracteres (< 3)
        reqCorto.setApellidoPaterno("Pe"); // 2 caracteres (< 3)
        reqCorto.setApellidoMaterno("Lo1"); // Contiene número

        Set<String> invalidosCorto = camposInvalidos(reqCorto);
        assertTrue(invalidosCorto.contains("nombre"));
        assertTrue(invalidosCorto.contains("apellidoPaterno"));
        assertTrue(invalidosCorto.contains("apellidoMaterno"));

        com.proyecto.servicios.model.clientes.ClienteRequest reqLargo = clienteValidoBase();
        reqLargo.setNombre("A".repeat(53)); // 53 caracteres (> 52)
        reqLargo.setApellidoPaterno("B".repeat(53));
        reqLargo.setApellidoMaterno("C".repeat(53));

        Set<String> invalidosLargo = camposInvalidos(reqLargo);
        assertTrue(invalidosLargo.contains("nombre"));
        assertTrue(invalidosLargo.contains("apellidoPaterno"));
        assertTrue(invalidosLargo.contains("apellidoMaterno"));
    }

    @Test
    void pagoRequest_NumeroCuentaConLetras_EsRechazado() {
        com.proyecto.servicios.model.transacciones.PagoRequest pago = com.proyecto.servicios.model.transacciones.PagoRequest.builder()
                .numeroCuenta("12345678901234AB") // Contiene letras
                .idServicio(2284L)
                .idProducto(14302L)
                .monto(new java.math.BigDecimal("100.00"))
                .idDistribuidor(999)
                .referencia("5512345678")
                .bandera("T")
                .pin("Password123!")
                .idempotencyKey("idemp-001")
                .build();

        assertTrue(camposInvalidos(pago).contains("numeroCuenta"));
    }

    @Test
    void pagoRequest_UpcDebeSerExactamente10CaracteresAlfanumericosConLetras() {
        com.proyecto.servicios.model.transacciones.PagoRequest pagoUpcSoloDigitos = com.proyecto.servicios.model.transacciones.PagoRequest.builder()
                .numeroCuenta("1234567890123456")
                .idServicio(2284L)
                .idProducto(14302L)
                .monto(new java.math.BigDecimal("200.00"))
                .idDistribuidor(999)
                .referencia("1111111111")
                .bandera("T")
                .pin("Password123!")
                .upc("7501430289") // Solo dígitos numéricos no permitido
                .idempotencyKey("idemp-upc-001")
                .build();

        assertTrue(camposInvalidos(pagoUpcSoloDigitos).contains("upc"));

        com.proyecto.servicios.model.transacciones.PagoRequest pagoUpcCorto = com.proyecto.servicios.model.transacciones.PagoRequest.builder()
                .numeroCuenta("1234567890123456")
                .idServicio(2284L)
                .idProducto(14302L)
                .monto(new java.math.BigDecimal("200.00"))
                .idDistribuidor(999)
                .referencia("1111111111")
                .bandera("T")
                .pin("Password123!")
                .upc("ABC12") // Menos de 10 caracteres
                .idempotencyKey("idemp-upc-002")
                .build();

        assertTrue(camposInvalidos(pagoUpcCorto).contains("upc"));

        com.proyecto.servicios.model.transacciones.PagoRequest pagoUpcValido = com.proyecto.servicios.model.transacciones.PagoRequest.builder()
                .numeroCuenta("1234567890123456")
                .idServicio(2284L)
                .idProducto(14302L)
                .monto(new java.math.BigDecimal("200.00"))
                .idDistribuidor(999)
                .referencia("1111111111")
                .bandera("T")
                .pin("Password123!")
                .upc("GPZ8315ZT1") // Cadena alfanumérica de 10 caracteres
                .idempotencyKey("idemp-upc-003")
                .build();

        assertTrue(validator.validate(pagoUpcValido).isEmpty());
    }
}
