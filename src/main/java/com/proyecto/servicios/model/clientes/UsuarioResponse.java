package com.proyecto.servicios.model.clientes;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;



@Getter
@Setter
@NoArgsConstructor
@SuppressWarnings("java:S2143") // Contrato DTO de respuesta y compatibilidad con Swagger/Usuario basados en java.util.Date
public class UsuarioResponse {

    @io.swagger.v3.oas.annotations.media.Schema(example = "1")
    private Long id;
    @io.swagger.v3.oas.annotations.media.Schema(example = "1")
    private Long clienteId;
    @io.swagger.v3.oas.annotations.media.Schema(example = "juan.perez@email.com")
    private String correo;
    @io.swagger.v3.oas.annotations.media.Schema(example = "true")
    private boolean activo;
    @io.swagger.v3.oas.annotations.media.Schema(example = "104829104829104829104")
    private String googleSub;
    @io.swagger.v3.oas.annotations.media.Schema(example = "https://lh3.googleusercontent.com/a/...")
    private String fotoUrl;
    @io.swagger.v3.oas.annotations.media.Schema(example = "GOOGLE")
    private String proveedor;
    @io.swagger.v3.oas.annotations.media.Schema(example = "2026-01-15T10:30:00")
    private java.util.Date fechaCreacion;
    @io.swagger.v3.oas.annotations.media.Schema(example = "2026-01-15T10:30:00")
    private java.util.Date fechaActualizacion;
}
