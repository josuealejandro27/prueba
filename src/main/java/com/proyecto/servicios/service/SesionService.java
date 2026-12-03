package com.proyecto.servicios.service;

import com.proyecto.servicios.entity.clientes.Usuario;
import com.proyecto.servicios.entity.seguridad.SesionActiva;
import com.proyecto.servicios.model.sesion.CerrarSesionRequest;
import com.proyecto.servicios.model.sesion.SesionResponse;

/**
 * Servicio de administración de sesiones únicas centralizadas para Web y Flutter.
 * Garantiza que cada usuario tenga como máximo una única sesión activa en toda la plataforma.
 */
public interface SesionService {

    /**
     * Registra una nueva sesión activa para el usuario, cerrando previamente cualquier otra sesión activa anterior.
     */
    SesionActiva registrarNuevaSesion(Usuario usuario, String rawToken, String plataforma, String deviceInfo, String ipOrigen);

    /**
     * Obtiene el estado y detalles de la sesión activa del usuario autenticado.
     */
    SesionResponse obtenerSesionActiva();

    /**
     * Cierra de forma voluntaria la sesión activa actual del usuario autenticado.
     */
    SesionResponse cerrarSesionActual();

    /**
     * Invalida remotamente una sesión previa (por ejemplo, al iniciar sesión desde otro cliente).
     */
    SesionResponse cerrarSesionRemota(CerrarSesionRequest request);

    /**
     * Verifica contra la base de datos si el token corresponde a una sesión en estado ACTIVA y no expirada.
     */
    boolean esSesionActivaValida(String rawToken);

    /**
     * Actualiza la marca de tiempo de última actividad de la sesión.
     */
    void registrarActividad(String rawToken);
}

