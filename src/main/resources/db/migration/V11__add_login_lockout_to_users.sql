-- =========================
-- ALTER users table
-- Account lockout after repeated failed logins (brute-force protection).
-- failed_login_attempts: consecutive failed logins since the last successful one.
-- locked_until: the account is locked until this moment; NULL when not locked.
-- Existing rows start with 0 failed attempts and no lock.
-- =========================

ALTER TABLE users ADD COLUMN failed_login_attempts INTEGER NOT NULL DEFAULT 0;
ALTER TABLE users ADD COLUMN locked_until TIMESTAMPTZ NULL;