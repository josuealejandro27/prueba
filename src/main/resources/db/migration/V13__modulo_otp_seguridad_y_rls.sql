-- ==============================================================================
-- Migración V13: Creación de la tabla de Desafíos OTP y Políticas RLS
-- ==============================================================================
-- 1. Tabla desafios_otp con almacenamiento seguro de códigos mediante hash HMAC-SHA-256.
-- 2. Restricciones de integridad, estados controlados y conteo de intentos fallidos.
-- 3. Activación de Row Level Security (RLS) y revocación a roles públicos.
-- ==============================================================================

SET lock_timeout = '5s';

CREATE TABLE IF NOT EXISTS desafios_otp (
    id BIGSERIAL PRIMARY KEY,
    desafio_id VARCHAR(36) NOT NULL UNIQUE,
    usuario_id BIGINT NOT NULL,
    codigo_hash VARCHAR(64) NOT NULL,
    proposito VARCHAR(30) NOT NULL,
    operacion_id VARCHAR(100),
    monto DECIMAL(10, 2),
    intentos_fallidos INTEGER NOT NULL DEFAULT 0,
    max_intentos INTEGER NOT NULL DEFAULT 3,
    estado VARCHAR(20) NOT NULL DEFAULT 'PENDIENTE',
    fecha_creacion TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    fecha_expiracion TIMESTAMP NOT NULL,
    fecha_consumo TIMESTAMP,
    CONSTRAINT fk_desafio_usuario FOREIGN KEY (usuario_id) REFERENCES usuario(id) ON DELETE CASCADE,
    CONSTRAINT chk_estado_otp CHECK (estado IN ('PENDIENTE', 'CONSUMIDO', 'EXPIRADO', 'BLOQUEADO')),
    CONSTRAINT chk_proposito_otp CHECK (proposito IN ('LOGIN', 'PAGO_SERVICIO', 'RETIRO', 'CAMBIO_SEGURIDAD'))
);

CREATE INDEX IF NOT EXISTS idx_desafios_otp_id ON desafios_otp(desafio_id);
CREATE INDEX IF NOT EXISTS idx_desafios_otp_usuario ON desafios_otp(usuario_id);
CREATE INDEX IF NOT EXISTS idx_desafios_otp_estado ON desafios_otp(estado);
CREATE INDEX IF NOT EXISTS idx_desafios_otp_operacion ON desafios_otp(operacion_id);

-- Activar Row Level Security (RLS)
ALTER TABLE IF EXISTS desafios_otp ENABLE ROW LEVEL SECURITY;

-- Revocar permisos a roles públicos de PostgREST
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'anon') THEN
        REVOKE ALL PRIVILEGES ON TABLE desafios_otp FROM anon;
    END IF;
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'authenticated') THEN
        REVOKE ALL PRIVILEGES ON TABLE desafios_otp FROM authenticated;
    END IF;
    REVOKE ALL PRIVILEGES ON TABLE desafios_otp FROM PUBLIC;

    -- Política para service_role (backend operativo)
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'service_role') THEN
        DROP POLICY IF EXISTS desafios_otp_service_role_policy ON public.desafios_otp;
        CREATE POLICY desafios_otp_service_role_policy ON public.desafios_otp
            FOR ALL TO service_role
            USING (usuario_id > 0)
            WITH CHECK (usuario_id > 0 AND length(codigo_hash) = 64);
    END IF;
END $$;

