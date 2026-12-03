package com.proyecto.servicios.repositorys.seguridad;

import com.proyecto.servicios.entity.seguridad.SesionActiva;
import com.proyecto.servicios.enums.EstadoSesion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SesionActivaRepository extends JpaRepository<SesionActiva, Long> {

    Optional<SesionActiva> findBySessionId(String sessionId);

    Optional<SesionActiva> findBySessionTokenHash(String sessionTokenHash);

    Optional<SesionActiva> findByUsuarioIdAndEstado(Long usuarioId, EstadoSesion estado);

    List<SesionActiva> findAllByUsuarioIdAndEstado(Long usuarioId, EstadoSesion estado);
}

