CREATE TABLE IF NOT EXISTS users (
 id BIGINT AUTO_INCREMENT PRIMARY KEY,
 username VARCHAR(32) NOT NULL UNIQUE,
 password_hash VARCHAR(255) NOT NULL,
 nickname VARCHAR(24) NOT NULL,
 created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 email VARCHAR(254) NULL, email_verified_at TIMESTAMP NULL
);
CREATE TABLE IF NOT EXISTS sm6_sessions (
 session_key CHAR(64) PRIMARY KEY,
 user_id BIGINT NOT NULL,
 credential_tag CHAR(64) NOT NULL,
 expires_ms BIGINT NOT NULL,
 INDEX sm6_expiry(expires_ms), INDEX sm6_account(user_id),
 FOREIGN KEY(user_id) REFERENCES users(id) ON DELETE CASCADE
);
