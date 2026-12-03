-- Migración V15: Campos de recibo para transacciones financieras (UPC 10 dígitos y fecha_envio)
-- y soporte de propósito LOGIN_2FA en desafios_otp

ALTER TABLE transacciones_financieras
    ADD COLUMN IF NOT EXISTS upc VARCHAR(10);

ALTER TABLE transacciones_financieras
    ADD COLUMN IF NOT EXISTS fecha_envio TIMESTAMP;

ALTER TABLE desafios_otp
    DROP CONSTRAINT IF EXISTS chk_proposito_otp;

ALTER TABLE desafios_otp
    ADD CONSTRAINT chk_proposito_otp
    CHECK (proposito IN ('LOGIN', 'LOGIN_2FA', 'PAGO_SERVICIO', 'RETIRO', 'CAMBIO_SEGURIDAD'));
