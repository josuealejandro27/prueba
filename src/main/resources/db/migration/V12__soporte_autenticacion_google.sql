-- ==============================================================================
-- Migración V12: Soporte para autenticación federada Google OAuth 2.0 / OpenID Connect
-- ==============================================================================
-- 1. Permite que password y cliente_id sean opcionales en la tabla usuario
--    (los usuarios federados no tienen contraseña local y pueden asociar su perfil cliente KYC posteriormente).
-- 2. Agrega columnas google_sub, foto_url y proveedor a usuario.
-- 3. Actualiza políticas RLS para admitir usuarios federados.
-- ==============================================================================

SET lock_timeout = '5s';

ALTER TABLE usuario ALTER COLUMN password DROP NOT NULL;
ALTER TABLE usuario ALTER COLUMN cliente_id DROP NOT NULL;

ALTER TABLE usuario ADD COLUMN IF NOT EXISTS google_sub VARCHAR(100) UNIQUE;
ALTER TABLE usuario ADD COLUMN IF NOT EXISTS foto_url VARCHAR(500);
ALTER TABLE usuario ADD COLUMN IF NOT EXISTS proveedor VARCHAR(20) NOT NULL DEFAULT 'LOCAL';

CREATE INDEX IF NOT EXISTS idx_usuario_google_sub ON usuario(google_sub);

-- Actualizar política de service_role para admitir usuarios federados
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'service_role') THEN
        DROP POLICY IF EXISTS usuario_service_role_policy ON public.usuario;
        CREATE POLICY usuario_service_role_policy ON public.usuario
            FOR ALL TO service_role
            USING (id > 0)
            WITH CHECK (id > 0 AND length(correo) > 3);
    END IF;
END $$;

