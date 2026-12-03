package com.proyecto.servicios.model.sesion;

import com.proyecto.servicios.enums.EstadoSesion;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * DTO con el estado e información de una sesión de usuario.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SesionResponse {

    @Schema(description = "Identificador único de la sesión (UUID)", example = "a1b2c3d4-e5f6-7890-abcd-ef1234567890")
    private String sessionId;

    @Schema(description = "ID del usuario propietario de la sesión", example = "1")
    private Long usuarioId;

    @Schema(description = "Correo del usuario", example = "usuario@gmail.com")
    private String correo;

    @Schema(description = "Plataforma de origen", example = "FLUTTER_MOBILE", allowableValues = {"WEB", "FLUTTER_MOBILE", "FLUTTER_WEB"})
    private String plataforma;

    @Schema(description = "Información del dispositivo cliente", example = "Pixel 8 Pro - Android 14")
    private String deviceInfo;

    @Schema(description = "Dirección IP de conexión del cliente")
    private String ipOrigen;

    @Schema(description = "Estado actual de la sesión", example = "ACTIVA")
    private EstadoSesion estado;

    @Schema(description = "Fecha de inicio de sesión", example = "2026-11-17T18:00:00")
    private LocalDateTime fechaCreacion;

    @Schema(description = "Fecha de expiración máxima de la sesión", example = "2026-11-18T18:00:00")
    private LocalDateTime fechaExpiracion;

    @Schema(description = "Marca de tiempo de la última actividad registrada", example = "2026-11-17T18:35:10")
    private LocalDateTime ultimaActividad;

    @Schema(description = "Fecha de cierre o invalidación de la sesión", example = "2026-11-17T18:40:00")
    private LocalDateTime fechaCierre;
}

