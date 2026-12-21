-- Older files have no uploader attribution. Preserve them; quota accounting starts at upgrade.
CREATE TABLE user_uploads (
 user_id BIGINT NOT NULL,
 song_id BIGINT NOT NULL,
 uploaded_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 PRIMARY KEY(user_id, song_id),
 CONSTRAINT fk_upload_user FOREIGN KEY(user_id) REFERENCES users(id) ON DELETE CASCADE,
 CONSTRAINT fk_upload_song FOREIGN KEY(song_id) REFERENCES songs(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
