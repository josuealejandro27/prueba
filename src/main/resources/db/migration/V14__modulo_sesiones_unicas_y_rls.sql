-- ==============================================================================
-- Migración V14: Módulo de Sesiones Únicas Centralizadas y Políticas RLS
-- ==============================================================================
-- 1. Tabla sesiones_activas con soporte para Web y Flutter.
-- 2. Restricción única parcial en PostgreSQL: garantiza una sola sesión 'ACTIVA' por usuario.
-- 3. Activación de Row Level Security (RLS) y revocación a roles públicos.
-- ==============================================================================

SET lock_timeout = '5s';

CREATE TABLE IF NOT EXISTS sesiones_activas (
    id BIGSERIAL PRIMARY KEY,
    session_id VARCHAR(36) NOT NULL UNIQUE,
    session_token_hash VARCHAR(64) NOT NULL UNIQUE,
    usuario_id BIGINT NOT NULL,
    plataforma VARCHAR(30) NOT NULL,
    device_info VARCHAR(255),
    ip_origen VARCHAR(45),
    estado VARCHAR(20) NOT NULL DEFAULT 'ACTIVA',
    fecha_creacion TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    fecha_expiracion TIMESTAMP NOT NULL,
    ultima_actividad TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    fecha_cierre TIMESTAMP,
    CONSTRAINT fk_sesion_usuario FOREIGN KEY (usuario_id) REFERENCES usuario(id) ON DELETE CASCADE,
    CONSTRAINT chk_estado_sesion CHECK (estado IN ('ACTIVA', 'CERRADA_MANUAL', 'CERRADA_REMOTA', 'EXPIRADA', 'INVALIDADA'))
);

CREATE INDEX IF NOT EXISTS idx_sesiones_usuario ON sesiones_activas(usuario_id);
CREATE INDEX IF NOT EXISTS idx_sesiones_token_hash ON sesiones_activas(session_token_hash);
CREATE INDEX IF NOT EXISTS idx_sesiones_estado ON sesiones_activas(estado);

-- Restricción estricta de unicidad: Una sola sesión ACTIVA por usuario en la base de datos
CREATE UNIQUE INDEX IF NOT EXISTS idx_sesion_unica_activa ON sesiones_activas(usuario_id) WHERE (estado = 'ACTIVA');

-- Activar Row Level Security (RLS)
ALTER TABLE IF EXISTS sesiones_activas ENABLE ROW LEVEL SECURITY;

-- Revocación de privilegios a roles públicos de Supabase
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'anon') THEN
        REVOKE ALL PRIVILEGES ON TABLE sesiones_activas FROM anon;
    END IF;
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'authenticated') THEN
        REVOKE ALL PRIVILEGES ON TABLE sesiones_activas FROM authenticated;
    END IF;
    REVOKE ALL PRIVILEGES ON TABLE sesiones_activas FROM PUBLIC;

    -- Política para service_role (backend)
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'service_role') THEN
        DROP POLICY IF EXISTS sesiones_activas_service_role_policy ON public.sesiones_activas;
        CREATE POLICY sesiones_activas_service_role_policy ON public.sesiones_activas
            FOR ALL TO service_role
            USING (usuario_id > 0)
            WITH CHECK (usuario_id > 0 AND length(session_token_hash) = 64);
    END IF;
END $$;

