-- =========================
-- ALTER users table
-- Add email and mustChangePassword points (must_change_password), enforcing password change.

-- Prerequisites for smooth application of this alter (the database must be
-- empty OR in case of an existing database, temporary values must be applied.
-- Such as: 1) email NULL instead of NOT NULL, 2) a fake temporary email derived from the username
-- in order to be unique and 3) after that, the email column is set to NOT NULL and UNIQUE is also added.)
-- =========================

ALTER TABLE users ADD COLUMN email VARCHAR(255) NOT NULL;
ALTER TABLE users ADD CONSTRAINT uk_users_email UNIQUE (email);

ALTER TABLE users ADD COLUMN must_change_password BOOLEAN NOT NULL DEFAULT FALSE;

-- Expiry of the emailed temporary password; NULL when no temporary password is active
ALTER TABLE users ADD COLUMN temporary_password_expires_at TIMESTAMPTZ NULL;