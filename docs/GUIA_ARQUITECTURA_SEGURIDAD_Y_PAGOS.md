# Guía de Arquitectura Integral: Seguridad, Autenticación Google, OTP, Sesiones y Pagos

Esta guía documenta la arquitectura técnica, los contratos REST y los procedimientos operativos de la plataforma de comercio digital y sistema bancario core integrado con **Gesto Pago**, **Google Identity**, **OTP 2FA**, **Supabase (PostgreSQL)** y **MongoDB**, optimizado para clientes **Web** y aplicaciones móviles desarrolladas en **Flutter**.

---

## 1. Principios de Arquitectura y Diseño

1. **Autenticación Centralizada Google Identity (OAuth 2.0 / OpenID Connect):**
   - Se sustituye el inicio de sesión tradicional basado en contraseñas locales por la autenticación federada con Google.
   - El backend valida criptográficamente los tokens de Google (firma RSA, emisor `accounts.google.com`, audiencia correspondiente y expiración).
   - Desacoplamiento estricto de secretos: el `Google Client Secret` reside **exclusivamente en el backend** y nunca se expone a Flutter ni a clientes web.
2. **Segundo Factor OTP Interno y Criptografía de Grado Empresarial:**
   - Códigos numéricos de 6 dígitos generados mediante `SecureRandom`.
   - Almacenamiento seguro mediante HMAC-SHA-256 utilizando una clave secreta protegida en variables de entorno (`OTP_SECRET_KEY`).
   - Comparación en tiempo constante (`MessageDigest.isEqual`) para mitigar ataques de temporización (*timing attacks*).
   - Bloqueo por intentos máximos (3 intentos) y expiración configurable (300 segundos).
3. **Autorización en Dos Fases para Compras y Pagos:**
   - El débito bancario y el envío a Gesto Pago (`sendTx.do`) exigen una autorización previa verificada mediante un `otpAuthToken` vinculado a la clave de idempotencia (`idempotencyKey`) de la operación.
4. **Administración de Sesión Única Centralizada:**
   - Un usuario puede tener **como máximo una sesión activa simultánea** en toda la plataforma (Web o Flutter).
   - Inicio de sesión en un dispositivo nuevo invalida o cierra remotamente la sesión anterior.
   - El filtro `JwtAuthenticationFilter` verifica en cada petición contra la tabla `sesiones_activas` mediante el hash SHA-256 del token JWT.
5. **Seguridad Anti-IDOR (Insecure Direct Object Reference):**
   - El usuario solo puede consultar y operar cuentas e historiales pertenecientes a su identidad autenticada resuelta desde el `SecurityContextHolder`.
6. **Contratos REST Uniformes y Políticas CORS:**
   - Todas las respuestas utilizan la estructura estándar `ApiResponse<T>` con `code`, `message`, `timestamp` y `data`.
   - Los endpoints de negocio utilizan métodos `POST` con cuerpos JSON `@Valid @RequestBody`, evitando `@PathVariable` y `@RequestParam`.

---

## 2. Flujo de Autenticación Google OAuth 2.0 / OIDC

```
[ Cliente Web ]                                        [ Backend Spring Boot ]                       [ Google Identity ]
       |                                                         |                                           |
       |--- 1. Redirige a Google con Client ID Web ------------->|                                           |
       |                                                         |                                           |
       |<-- 2. Usuario consiente; Google devuelve Auth Code ----|                                           |
       |                                                         |                                           |
       |--- 3. POST /auth/google/token { code, redirectUri } --->|                                           |
       |                                                         |--- 4. POST /oauth2/v4/token ------------->|
       |                                                         |       (Client ID + Client Secret + Code)  |
       |                                                         |<-- 5. Devuelve { id_token, access_token }--|
       |                                                         |                                           |
       |                                                         |--- 6. Valida firma RSA, sub, aud, exp ----|
       |                                                         |--- 7. Asocia/Crea Usuario en BD ----------|
       |                                                         |--- 8. Registra Sesión Única Activa -------|
       |<-- 9. Retorna ApiResponse<GoogleLoginResponse> (JWT) ---|                                           |

[ Flutter Móvil ]                                      [ Backend Spring Boot ]                       [ Google Identity ]
       |                                                         |                                           |
       |--- 1. Login con SDK nativo google_sign_in ------------->|                                           |
       |<-- 2. SDK obtiene ID Token firmado por Google ----------|                                           |
       |                                                         |                                           |
       |--- 3. POST /auth/google/verify-token { idToken } ------>|                                           |
       |                                                         |--- 4. GoogleIdTokenVerifier valida -------|
       |                                                         |       firma con certificados públicos     |
       |                                                         |--- 5. Asocia/Crea Usuario en BD ----------|
       |                                                         |--- 6. Registra Sesión Única Activa -------|
       |<-- 7. Retorna ApiResponse<GoogleLoginResponse> (JWT) ---|                                           |
```

---

## 3. Flujo de Pago con Doble Factor OTP

```
[ Cliente (Flutter / Web) ]                              [ Backend Core ]                           [ Gesto Pago ]
             |                                                  |                                          |
             |--- 1. POST /otp/generar ------------------------>|                                          |
             |       { proposito: "AUTORIZACION_PAGO",          |                                          |
             |         idempotencyKey: "uuid-pago-01" }         |                                          |
             |                                                  |-- Genera código 6 dígitos                |
             |                                                  |-- Guarda HMAC-SHA-256 en BD              |
             |<-- 2. Retorna { desafioId, expiracion } ---------|                                          |
             |                                                  |                                          |
             |--- 3. POST /otp/validar ------------------------>|                                          |
             |       { desafioId, codigo: "123456" }            |                                          |
             |                                                  |-- Valida hash y vigencia                 |
             |                                                  |-- Marca OTP como CONSUMIDO               |
             |                                                  |-- Emite otpAuthToken (HMAC)              |
             |<-- 4. Retorna { valido: true, otpAuthToken } ----|                                          |
             |                                                  |                                          |
             |--- 5. POST /transacciones/pago ----------------->|                                          |
             |       { idempotencyKey: "uuid-pago-01",          |                                          |
             |         otpAuthToken: "token-autorizacion", ... }|                                          |
             |                                                  |-- Verifica autorización de OTP           |
             |                                                  |-- Verifica catálogo en MongoDB           |
             |                                                  |-- Reserva saldo en PostgreSQL            |
             |                                                  |--- 6. POST /sendTx.do (cifrado AES) ---->|
             |                                                  |<-- 7. Respuesta de Gesto Pago -----------|
             |                                                  |-- Aplica débito definitivo               |
             |<-- 8. Retorna ApiResponse<PagoResponse> ---------|                                          |
```

---

## 4. Matriz de Endpoints de la API REST

Todos los endpoints que requieren autenticación deben incluir el encabezado `Authorization: Bearer <token_jwt>`.

| Endpoint | Método | Autenticación | Criterio Anti-IDOR | Descripción |
| :--- | :--- | :--- | :--- | :--- |
| `/auth/google/token` | POST | Pública | N/A | Intercambio de Authorization Code (Web OAuth) por sesión JWT. |
| `/auth/google/verify-token` | POST | Pública | N/A | Validación de Google ID Token (Flutter Móvil) por sesión JWT. |
| `/auth/logout` | POST | Requerida | Sesión actual | Cierre de sesión voluntario del usuario autenticado. |
| `/otp/generar` | POST | Requerida | Usuario en sesión | Generación de desafío OTP de 6 dígitos asociado a la operación. |
| `/otp/validar` | POST | Requerida | Usuario en sesión | Validación y consumo de un solo uso del código OTP. |
| `/sesiones/activa` | POST | Requerida | Usuario en sesión | Consulta el estado y dispositivo de la sesión única activa. |
| `/sesiones/cerrar` | POST | Requerida | Usuario en sesión | Cierre de la sesión activa en el dispositivo actual. |
| `/sesiones/cerrar-remota` | POST | Requerida | Usuario en sesión | Invalida remotamente una sesión previa identificada por UUID. |
| `/catalogo/productos` | POST | Requerida | Ninguno | Catálogo oficial sincronizado con logos (`https://gestopago.portalventas.net/logos/{idServicio}.png`). |
| `/historial/consultar` | POST | Requerida | `clienteId` forzado al JWT | Consulta paginada del historial de compras y pagos. |
| `/historial/detalle` | POST | Requerida | Valida titularidad | Detalle completo de una transacción por folio o ID. |
| `/transacciones/pago` | POST | Requerida | Valida cuenta y OTP | Autorización y procesamiento de pago de servicio o recarga. |
| `/transacciones/consultar` | POST | Requerida | Valida cuenta bancaria | Consulta de estado de una transacción por clave de idempotencia. |

---

## 5. Configuración de Variables de Entorno

Configurar las siguientes variables en `.env` (desarrollo local) o en el panel de secretos del proveedor en la nube (Render, AWS, GCP):

```bash
# Base de datos Supabase / PostgreSQL
SUPABASE_DB_HOST=aws-0-us-east-1.pooler.supabase.com
SUPABASE_DB_PORT=5432
SUPABASE_DB_NAME=postgres
SUPABASE_DB_USERNAME=postgres.odwnbycqnyxaohqnyjbv
SUPABASE_DB_PASSWORD=tu_password_supabase
SUPABASE_DB_URL=jdbc:postgresql://${SUPABASE_DB_HOST}:${SUPABASE_DB_PORT}/${SUPABASE_DB_NAME}?sslmode=require

# Caché MongoDB
MONGODB_URI=mongodb://localhost:27017/catalogo_cache
MONGODB_DATABASE=catalogo_cache

# Seguridad JWT y CORS
JWT_SECRET=tu_clave_secreta_jwt_de_al_menos_32_caracteres_12345
CORS_ALLOWED_ORIGINS=http://localhost:3000,http://localhost:5000,http://localhost:8080

# Google Identity (OAuth 2.0 / OpenID Connect)
GOOGLE_CLIENT_ID_WEB=tu_client_id_web.apps.googleusercontent.com
GOOGLE_CLIENT_ID_MOBILE=tu_client_id_mobile.apps.googleusercontent.com
GOOGLE_CLIENT_SECRET=tu_google_client_secret_privado_del_backend
GOOGLE_REDIRECT_URI=http://localhost:3000/auth/callback

# Segundo Factor OTP y Criptografía Interna
OTP_SECRET_KEY=tu_clave_secreta_otp_de_al_menos_32_caracteres_12345
OTP_EXPIRACION_SEGUNDOS=300
OTP_MAX_INTENTOS=3
INTERNAL_CRYPTO_AES_KEY=tu_clave_aes_gcm_interna_de_al_menos_32_caracteres_12345

# Integración Gesto Pago
GESTOPAGO_AUTH_URL=https://gestopago.portalventas.net
GESTOPAGO_DISTRIBUIDOR_ID=tu_distribuidor_id
GESTOPAGO_DISPOSITIVO_CODIGO=tu_dispositivo_codigo
GESTOPAGO_DISPOSITIVO_PASSWORD=tu_dispositivo_password
GESTOPAGO_PRODUCTOS_URL=https://gestopago.portalventas.net
GESTOPAGO_TX_URL=https://gestopago.portalventas.net
GESTOPAGO_AES_KEY=tu_clave_aes_gestopago
GESTOPAGO_AES_IV=tu_iv_16_bytes_gestopago
```

---

## 6. Procedimiento de Pruebas y Verificación

Para ejecutar la batería completa de pruebas automatizadas:
```powershell
Set-Location "c:\Users\josue\OneDrive\Documentos\Cuatrimestre_10\hasani\prueba"
$env:JAVA_HOME = "C:\Program Files\Java\jdk-21.0.12"
.\gradlew.bat test --no-daemon
```

Para generar el archivo ejecutable (`bootJar`):
```powershell
.\gradlew.bat bootJar --no-daemon
```
El archivo JAR resultante se ubicará en `build/libs/prueba-0.0.1-SNAPSHOT.jar`.
