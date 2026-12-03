package com.proyecto.servicios.model.clientes;

import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
@NoArgsConstructor
@SuppressWarnings("java:S2143") // Contrato DTO de entrada y compatibilidad con Jackson/PersonaFisica basados en java.util.Date
public class ClienteRequest {

    // Datos Personales
    @NotBlank(message = "El nombre es obligatorio")
    @Pattern(regexp = "^[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ\\s]{3,52}$", message = "El nombre solo puede contener letras y espacios (entre 3 y 52 caracteres)")
    @Size(min = 3, max = 52, message = "El nombre debe tener entre 3 y 52 caracteres")
    private String nombre;

    @Pattern(regexp = "^([a-zA-ZáéíóúÁÉÍÓÚñÑüÜ\\s]{3,52})?$", message = "El segundo nombre solo puede contener letras y espacios (entre 3 y 52 caracteres)")
    @Size(max = 52, message = "El segundo nombre no puede tener más de 52 caracteres")
    private String segundoNombre;

    @NotBlank(message = "El apellido paterno es obligatorio")
    @Pattern(regexp = "^[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ\\s]{3,52}$", message = "El apellido paterno solo puede contener letras y espacios (entre 3 y 52 caracteres)")
    @Size(min = 3, max = 52, message = "El apellido paterno debe tener entre 3 y 52 caracteres")
    private String apellidoPaterno;

    @NotBlank(message = "El apellido materno es obligatorio")
    @Pattern(regexp = "^[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ\\s]{3,52}$", message = "El apellido materno solo puede contener letras y espacios (entre 3 y 52 caracteres)")
    @Size(min = 3, max = 52, message = "El apellido materno debe tener entre 3 y 52 caracteres")
    private String apellidoMaterno;

    @NotNull(message = "La fecha de nacimiento es obligatoria")
    @Past(message = "La fecha de nacimiento no puede ser una fecha futura")
    private java.util.Date fechaNacimiento;

    @NotBlank(message = "La CURP es obligatoria")
    @Pattern(regexp = "^[A-Za-z0-9]{18}$", message = "La CURP debe tener exactamente 18 caracteres")
    private String curp;

    @NotBlank(message = "El RFC es obligatorio")
    @Pattern(regexp = "^[A-Za-z0-9]{10}$|^[A-Za-z0-9]{13}$", message = "El RFC debe tener 10 o 13 caracteres")
    private String rfc;

    @NotNull(message = "El género es obligatorio")
    @Positive(message = "El género debe ser un identificador numérico positivo")
    private Long generoId;

    @NotNull(message = "La nacionalidad es obligatoria")
    @Positive(message = "La nacionalidad debe ser un identificador numérico positivo")
    private Long nacionalidadId;

    @NotNull(message = "El estado civil es obligatorio")
    @Positive(message = "El estado civil debe ser un identificador numérico positivo")
    private Long estadoCivilId;

    // Datos de Contacto
    @NotBlank(message = "El correo electrónico es obligatorio")
    @Email(regexp = "^[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}$", message = "El correo electrónico no tiene un formato válido")
    @Size(max = 100, message = "El correo electrónico no puede tener más de 100 caracteres")
    private String correo;

    @NotNull(message = "La LADA es obligatoria")
    @Min(value = 1, message = "La LADA debe ser un valor positivo")
    @Max(value = 999, message = "La LADA no puede ser mayor a 999")
    private Short lada;

    @NotNull(message = "El número de teléfono es obligatorio")
    @Min(value = 1000000000, message = "El número de teléfono debe tener exactamente 10 dígitos")
    @Max(value = 9999999999L, message = "El número de teléfono debe tener exactamente 10 dígitos")
    private Long numeroTelefono;

    @Min(value = 1000000000, message = "El número de teléfono alternativo debe tener exactamente 10 dígitos")
    @Max(value = 9999999999L, message = "El número de teléfono alternativo debe tener exactamente 10 dígitos")
    private Long numeroTelefono2;

    // Domicilio
    @NotBlank(message = "La calle es obligatoria")
    @Size(max = 100, message = "La calle no puede tener más de 100 caracteres")
    private String calle;

    @NotNull(message = "El número exterior es obligatorio")
    @Min(value = 1, message = "El número exterior debe ser un valor positivo")
    private Short noExterior;

    @Min(value = 1, message = "El número interior debe ser un valor positivo")
    private Short noInterior;

    @NotBlank(message = "La colonia es obligatoria")
    @Size(max = 100, message = "La colonia no puede tener más de 100 caracteres")
    private String colonia;

    @NotBlank(message = "El municipio es obligatorio")
    @Pattern(regexp = "^[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ\\s.]+$", message = "El municipio solo puede contener letras y espacios")
    @Size(max = 100, message = "El municipio no puede tener más de 100 caracteres")
    private String municipio;

    @NotBlank(message = "El estado es obligatorio")
    @Pattern(regexp = "^[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ\\s.]+$", message = "El estado solo puede contener letras y espacios")
    @Size(max = 100, message = "El estado no puede tener más de 100 caracteres")
    private String estado;

    @NotNull(message = "El código postal es obligatorio")
    @Min(value = 1000, message = "El código postal debe tener exactamente 5 dígitos")
    @Max(value = 99999, message = "El código postal debe tener exactamente 5 dígitos")
    private Integer cp;

    @NotBlank(message = "El país es obligatorio")
    @Pattern(regexp = "^[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ\\s.]+$", message = "El país solo puede contener letras y espacios")
    @Size(max = 100, message = "El país no puede tener más de 100 caracteres")
    private String pais;

    // Información Laboral
    @NotBlank(message = "La ocupación es obligatoria")
    @Pattern(regexp = "^[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ\\s.]+$", message = "La ocupación solo puede contener letras y espacios")
    @Size(max = 100, message = "La ocupación no puede tener más de 100 caracteres")
    private String ocupacion;

    @NotBlank(message = "La empresa es obligatoria")
    @Size(max = 250, message = "La empresa no puede tener más de 250 caracteres")
    private String empresa;

    @NotNull(message = "El ingreso mensual es obligatorio")
    @DecimalMin(value = "0.0", inclusive = false, message = "El ingreso mensual debe ser mayor a cero")
    @Digits(integer = 6, fraction = 2, message = "El ingreso mensual no puede tener más de 6 dígitos enteros y 2 decimales")
    private BigDecimal ingresoMensual;

    // Cuenta Bancaria (si no se envía, inicia con $500.00 MXN por defecto)
    @DecimalMin(value = "0.0", message = "El saldo inicial no puede ser negativo")
    @Digits(integer = 8, fraction = 2, message = "El saldo inicial no puede tener más de 8 dígitos enteros y 2 decimales")
    private BigDecimal saldoInicial = new BigDecimal("500.00");

    // Contraseña para el usuario
    @NotBlank(message = "La contraseña es obligatoria")
    @Pattern(regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[@$!%*?&])[A-Za-z\\d@$!%*?&]{8,}$",
            message = "La contraseña debe tener al menos 8 caracteres, una letra mayúscula, una letra minúscula, un número y un carácter especial")
    private String password;
}
