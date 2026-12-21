CREATE TABLE sm11_guest (
 owner_key CHAR(64) PRIMARY KEY, seen_ms BIGINT NOT NULL, INDEX guest_expiry(seen_ms)
);
ALTER TABLE sm10_reports ADD COLUMN reviewed_ms BIGINT;
CREATE TABLE sm11_terms (
 user_id BIGINT PRIMARY KEY, version VARCHAR(48) NOT NULL, accepted_ms BIGINT NOT NULL,
 FOREIGN KEY(user_id) REFERENCES users(id) ON DELETE CASCADE
);
