package com.proyecto.servicios.model.clientes;

import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * DTO para actualización parcial de cliente (el id va dentro del cuerpo).
 * No incluye CURP, RFC ni número de cuenta (no modificables).
 */
@Getter
@Setter
@NoArgsConstructor
public class ClienteActualizaRequest {

    @NotNull(message = "El identificador del cliente es obligatorio")
    @Positive(message = "El identificador del cliente debe ser un valor positivo")
    private Long id;

    // Datos Personales (modificables)
    @Pattern(regexp = "^[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ\\s]{3,52}$", message = "El nombre solo puede contener letras y espacios (entre 3 y 52 caracteres)")
    @Size(min = 3, max = 52, message = "El nombre debe tener entre 3 y 52 caracteres")
    private String nombre;

    @Pattern(regexp = "^([a-zA-ZáéíóúÁÉÍÓÚñÑüÜ\\s]{3,52})?$", message = "El segundo nombre solo puede contener letras y espacios (entre 3 y 52 caracteres)")
    @Size(max = 52, message = "El segundo nombre no puede tener más de 52 caracteres")
    private String segundoNombre;

    @Pattern(regexp = "^[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ\\s]{3,52}$", message = "El apellido paterno solo puede contener letras y espacios (entre 3 y 52 caracteres)")
    @Size(min = 3, max = 52, message = "El apellido paterno debe tener entre 3 y 52 caracteres")
    private String apellidoPaterno;

    @Pattern(regexp = "^[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ\\s]{3,52}$", message = "El apellido materno solo puede contener letras y espacios (entre 3 y 52 caracteres)")
    @Size(min = 3, max = 52, message = "El apellido materno debe tener entre 3 y 52 caracteres")
    private String apellidoMaterno;

    @Past(message = "La fecha de nacimiento no puede ser una fecha futura")
    private java.util.Date fechaNacimiento;

    @Positive(message = "El género debe ser un identificador positivo")
    private Long generoId;

    @Positive(message = "La nacionalidad debe ser un identificador positivo")
    private Long nacionalidadId;

    @Positive(message = "El estado civil debe ser un identificador positivo")
    private Long estadoCivilId;

    // Datos de Contacto (modificables)
    @Email(regexp = "^[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}$", message = "El correo electrónico no tiene un formato válido")
    @Size(max = 100, message = "El correo electrónico no puede tener más de 100 caracteres")
    private String correo;

    @Min(value = 1, message = "La LADA debe ser un valor positivo")
    @Max(value = 999, message = "La LADA no puede ser mayor a 999")
    private Short lada;

    @Min(value = 1000000000, message = "El número de teléfono debe tener exactamente 10 dígitos")
    @Max(value = 9999999999L, message = "El número de teléfono debe tener exactamente 10 dígitos")
    private Long numeroTelefono;

    @Min(value = 1000000000, message = "El número de teléfono alternativo debe tener exactamente 10 dígitos")
    @Max(value = 9999999999L, message = "El número de teléfono alternativo debe tener exactamente 10 dígitos")
    private Long numeroTelefono2;

    // Domicilio (modificable)
    @Size(max = 100, message = "La calle no puede tener más de 100 caracteres")
    private String calle;

    @Min(value = 1, message = "El número exterior debe ser un valor positivo")
    private Short noExterior;

    @Min(value = 1, message = "El número interior debe ser un valor positivo")
    private Short noInterior;

    @Size(max = 100, message = "La colonia no puede tener más de 100 caracteres")
    private String colonia;

    @Pattern(regexp = "^[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ\\s.]+$", message = "El municipio solo puede contener letras y espacios")
    @Size(max = 100, message = "El municipio no puede tener más de 100 caracteres")
    private String municipio;

    @Pattern(regexp = "^[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ\\s.]+$", message = "El estado solo puede contener letras y espacios")
    @Size(max = 100, message = "El estado no puede tener más de 100 caracteres")
    private String estado;

    @Min(value = 1000, message = "El código postal debe tener exactamente 5 dígitos")
    @Max(value = 99999, message = "El código postal debe tener exactamente 5 dígitos")
    private Integer cp;

    @Pattern(regexp = "^[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ\\s.]+$", message = "El país solo puede contener letras y espacios")
    @Size(max = 100, message = "El país no puede tener más de 100 caracteres")
    private String pais;

    // Información Laboral (modificable)
    @Pattern(regexp = "^[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ\\s.]+$", message = "La ocupación solo puede contener letras y espacios")
    @Size(max = 100, message = "La ocupación no puede tener más de 100 caracteres")
    private String ocupacion;

    @Size(max = 250, message = "La empresa no puede tener más de 250 caracteres")
    private String empresa;

    @DecimalMin(value = "0.0", inclusive = false, message = "El ingreso mensual debe ser mayor a cero")
    @Digits(integer = 6, fraction = 2, message = "El ingreso mensual no puede tener más de 6 dígitos enteros y 2 decimales")
    private BigDecimal ingresoMensual;
}
