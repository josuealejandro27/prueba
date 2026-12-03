package com.proyecto.servicios.entity.seguridad;

import com.proyecto.servicios.entity.clientes.Usuario;
import com.proyecto.servicios.enums.EstadoOtp;
import com.proyecto.servicios.enums.PropositoOtp;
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

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Entidad que representa un desafío de autenticación OTP generado internamente por el servidor.
 * Almacena el hash seguro HMAC-SHA-256 (nunca el código en texto plano).
 */
@Entity
@Table(name = "desafios_otp")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DesafioOtp {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "desafio_id", nullable = false, unique = true, length = 36)
    private String desafioId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @Column(name = "codigo_hash", nullable = false, length = 64)
    @ToString.Exclude
    private String codigoHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "proposito", nullable = false, length = 30)
    private PropositoOtp proposito;

    @Column(name = "operacion_id", length = 100)
    private String operacionId;

    @Column(name = "monto", precision = 10, scale = 2)
    private BigDecimal monto;

    @Column(name = "intentos_fallidos", nullable = false)
    @Builder.Default
    private int intentosFallidos = 0;

    @Column(name = "max_intentos", nullable = false)
    @Builder.Default
    private int maxIntentos = 3;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado", nullable = false, length = 20)
    @Builder.Default
    private EstadoOtp estado = EstadoOtp.PENDIENTE;

    @Column(name = "fecha_creacion", nullable = false)
    private LocalDateTime fechaCreacion;

    @Column(name = "fecha_expiracion", nullable = false)
    private LocalDateTime fechaExpiracion;

    @Column(name = "fecha_consumo")
    private LocalDateTime fechaConsumo;
}

