-- Existing accounts keep working; email enrollment is opt-in after authenticated proof.
ALTER TABLE users ADD COLUMN email VARCHAR(254) NULL, ADD COLUMN email_verified_at TIMESTAMP NULL;
CREATE INDEX ix_users_email ON users(email);
