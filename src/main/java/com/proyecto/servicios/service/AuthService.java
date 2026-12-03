package com.proyecto.servicios.service;

import com.proyecto.servicios.model.auth.LoginRequest;
import com.proyecto.servicios.model.auth.LoginResponse;
import com.proyecto.servicios.model.auth.VerificarCorreoRequest;
import com.proyecto.servicios.model.auth.VerificarCorreoResponse;
import com.proyecto.servicios.model.auth.VerificarCurpRequest;
import com.proyecto.servicios.model.auth.VerificarCurpResponse;
import com.proyecto.servicios.model.auth.VerificarRfcRequest;
import com.proyecto.servicios.model.auth.VerificarRfcResponse;

public interface AuthService {

    LoginResponse login(LoginRequest request);

    VerificarCorreoResponse verificarCorreo(VerificarCorreoRequest request);

    VerificarCurpResponse verificarCurp(VerificarCurpRequest request);

    VerificarRfcResponse verificarRfc(VerificarRfcRequest request);
}
