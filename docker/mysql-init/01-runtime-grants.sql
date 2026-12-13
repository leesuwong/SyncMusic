-- Applies only when initializing a fresh Compose volume. Migration uses a separate root job.
REVOKE ALL PRIVILEGES ON syncmusic.* FROM 'syncmusic_app'@'%';
GRANT SELECT, INSERT, UPDATE, DELETE ON syncmusic.* TO 'syncmusic_app'@'%';
