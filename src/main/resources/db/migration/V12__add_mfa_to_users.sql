-- =========================
-- Multi-factor authentication (TOTP) support:
-- mfa_enabled: whether the user has completed MFA enrollment (default FALSE)
-- totp_secret: the user's TOTP shared secret, stored encrypted by the application; NULL until enrollment starts
-- =========================

ALTER TABLE users ADD COLUMN mfa_enabled boolean NOT NULL DEFAULT FALSE;
ALTER TABLE users ADD COLUMN totp_secret VARCHAR(255) NULL;