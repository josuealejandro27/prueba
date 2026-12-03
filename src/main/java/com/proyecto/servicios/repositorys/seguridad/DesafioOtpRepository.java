package com.proyecto.servicios.repositorys.seguridad;

import com.proyecto.servicios.entity.seguridad.DesafioOtp;
import com.proyecto.servicios.enums.EstadoOtp;
import com.proyecto.servicios.enums.PropositoOtp;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface DesafioOtpRepository extends JpaRepository<DesafioOtp, Long> {

    Optional<DesafioOtp> findByDesafioId(String desafioId);

    Optional<DesafioOtp> findByDesafioIdAndUsuarioId(String desafioId, Long usuarioId);

    List<DesafioOtp> findByUsuarioIdAndOperacionIdAndEstado(Long usuarioId, String operacionId, EstadoOtp estado);

    List<DesafioOtp> findByUsuarioIdAndPropositoAndEstado(Long usuarioId, PropositoOtp proposito, EstadoOtp estado);

    Optional<DesafioOtp> findByOperacionIdAndEstado(String operacionId, EstadoOtp estado);
}

