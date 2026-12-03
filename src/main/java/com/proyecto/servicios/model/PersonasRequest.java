package com.proyecto.servicios.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * DTO de entrada para crear o actualizar personas.
 */
@Getter
@Setter
@NoArgsConstructor
public class PersonasRequest {

    @NotBlank(message = "El nombre es obligatorio")
    @Pattern(regexp = "^[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ\\s]{3,52}$", message = "El nombre solo puede contener letras y espacios (entre 3 y 52 caracteres)")
    @Size(min = 3, max = 52, message = "El nombre debe tener entre 3 y 52 caracteres")
    private String nombre;

    @NotBlank(message = "El apellido paterno es obligatorio")
    @Pattern(regexp = "^[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ\\s]{3,52}$", message = "El apellido paterno solo puede contener letras y espacios (entre 3 y 52 caracteres)")
    @Size(min = 3, max = 52, message = "El apellido paterno debe tener entre 3 y 52 caracteres")
    private String apellidoP;

    @NotBlank(message = "El apellido materno es obligatorio")
    @Pattern(regexp = "^[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ\\s]{3,52}$", message = "El apellido materno solo puede contener letras y espacios (entre 3 y 52 caracteres)")
    @Size(min = 3, max = 52, message = "El apellido materno debe tener entre 3 y 52 caracteres")
    private String apellidoMaterno;
}
