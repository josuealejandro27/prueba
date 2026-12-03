package com.proyecto.servicios.model;

import com.proyecto.servicios.model.pagination.PaginaRequest;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Criterios de búsqueda de personas. Todos los campos son opcionales y combinables.
 * Sin filtros se devuelven todas las personas. Hereda la paginación configurable
 * ({@code pagina} y {@code tamano}) de {@link PaginaRequest}.
 */
@Getter
@Setter
@NoArgsConstructor
public class PersonasSearchRequest extends PaginaRequest {

    /** Coincidencia parcial por nombre (no requiere el nombre completo). */
    @Pattern(regexp = "^[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ\\s]*$", message = "El nombre solo puede contener letras y espacios")
    @Size(max = 52, message = "El nombre no puede tener más de 52 caracteres")
    @io.swagger.v3.oas.annotations.media.Schema(example = "Juan")
    private String nombre;

    /** Coincidencia parcial por apellido paterno. */
    @Pattern(regexp = "^[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ\\s]*$", message = "El apellido paterno solo puede contener letras y espacios")
    @Size(max = 52, message = "El apellido paterno no puede tener más de 52 caracteres")
    @io.swagger.v3.oas.annotations.media.Schema(example = "Pérez")
    private String apellidoP;

    /** Coincidencia parcial por apellido materno. */
    @Pattern(regexp = "^[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ\\s]*$", message = "El apellido materno solo puede contener letras y espacios")
    @Size(max = 52, message = "El apellido materno no puede tener más de 52 caracteres")
    @io.swagger.v3.oas.annotations.media.Schema(example = "López")
    private String apellidoMaterno;
}
