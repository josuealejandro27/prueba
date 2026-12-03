package com.proyecto.servicios.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * DTO de entrada para eliminar personas (baja lógica por nombre).
 */
@Getter
@Setter
@NoArgsConstructor
public class EliminaPersonaRequest {

    @NotBlank(message = "El nombre es obligatorio")
    @Pattern(regexp = "^[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ\\s]{3,52}$", message = "El nombre solo puede contener letras y espacios (entre 3 y 52 caracteres)")
    @Size(min = 3, max = 52, message = "El nombre debe tener entre 3 y 52 caracteres")
    private String nombre;
}
