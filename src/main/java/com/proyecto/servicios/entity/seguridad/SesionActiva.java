package com.proyecto.servicios.entity.seguridad;

import com.proyecto.servicios.entity.clientes.Usuario;
import com.proyecto.servicios.enums.EstadoSesion;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

import java.time.LocalDateTime;

/**
 * Entidad que representa la sesión activa de un usuario en el sistema.
 * El backend y PostgreSQL garantizan la exclusividad (una sola sesión activa por usuario).
 */
@Entity
@Table(name = "sesiones_activas")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SesionActiva {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "session_id", nullable = false, unique = true, length = 36)
    private String sessionId;

    @Column(name = "session_token_hash", nullable = false, unique = true, length = 64)
    @ToString.Exclude
    private String sessionTokenHash;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @Column(name = "plataforma", nullable = false, length = 30)
    private String plataforma;

    @Column(name = "device_info", length = 255)
    private String deviceInfo;

    @Column(name = "ip_origen", length = 45)
    private String ipOrigen;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado", nullable = false, length = 20)
    @Builder.Default
    private EstadoSesion estado = EstadoSesion.ACTIVA;

    @Column(name = "fecha_creacion", nullable = false)
    private LocalDateTime fechaCreacion;

    @Column(name = "fecha_expiracion", nullable = false)
    private LocalDateTime fechaExpiracion;

    @Column(name = "ultima_actividad", nullable = false)
    private LocalDateTime ultimaActividad;

    @Column(name = "fecha_cierre")
    private LocalDateTime fechaCierre;
}

