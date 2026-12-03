package com.proyecto.servicios.entity.clientes;

import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.Date;

@Entity
@Table(name = "usuario")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@SuppressWarnings("java:S2143") // Auditoría de persistencia JPA y contratos DTO basados en java.util.Date
public class Usuario {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cliente_id", nullable = true, unique = true)
    private PersonaFisica cliente;

    @NotBlank(message = "El correo electrónico es obligatorio")
    @Email(regexp = "^[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}$", message = "El correo electrónico no tiene un formato válido")
    @Size(max = 100, message = "El correo electrónico no puede tener más de 100 caracteres")
    @Column(nullable = false, name = "correo", length = 100, columnDefinition = "TEXT", unique = true)
    private String correo;

    @Column(name = "password", length = 255)
    private String password;

    @Column(name = "google_sub", length = 100, unique = true)
    private String googleSub;

    @Column(name = "foto_url", length = 500)
    private String fotoUrl;

    @Column(nullable = false, name = "proveedor", length = 20)
    private String proveedor = "LOCAL";

    @Column(nullable = false, name = "activo")
    private boolean activo;

    @Column(nullable = false, name = "fecha_creacion", updatable = false)
    private Date fechaCreacion;

    @Column(nullable = false, name = "fecha_actualizacion")
    private Date fechaActualizacion;

    @PrePersist
    protected void onCreate() {
        Date ahora = Date.from(Instant.now());
        fechaCreacion = ahora;
        fechaActualizacion = ahora;
    }

    @PreUpdate
    protected void onUpdate() {
        fechaActualizacion = Date.from(Instant.now());
    }
}
