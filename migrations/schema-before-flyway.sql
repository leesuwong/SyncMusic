-- SyncMusic 2: 신규 설치용. 기존 v1 DB는 migrations/migrate-v1-to-v2.sql을 먼저 실행합니다.
CREATE DATABASE IF NOT EXISTS syncmusic CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE syncmusic;
CREATE TABLE IF NOT EXISTS users (
 id BIGINT AUTO_INCREMENT PRIMARY KEY,
 username VARCHAR(32) NOT NULL UNIQUE,
 password_hash VARCHAR(255) NOT NULL,
 nickname VARCHAR(24) NOT NULL,
 created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS songs (
 id BIGINT AUTO_INCREMENT PRIMARY KEY,
 title VARCHAR(160) NOT NULL, artist VARCHAR(100), file_name VARCHAR(240) NOT NULL,
 file_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
 duration_ms BIGINT NOT NULL, file_size BIGINT NOT NULL DEFAULT 0, mime_type VARCHAR(100),
 source VARCHAR(16) NOT NULL DEFAULT 'LOCAL', external_id VARCHAR(32),
 created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 CHECK(duration_ms BETWEEN 1 AND 86400000), CHECK(file_size>=0)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS song_files (
 song_id BIGINT PRIMARY KEY, file_data LONGBLOB NOT NULL,
 FOREIGN KEY(song_id) REFERENCES songs(id)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS playlists (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT NOT NULL, name VARCHAR(60) NOT NULL,
 created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 UNIQUE(user_id,name), FOREIGN KEY(user_id) REFERENCES users(id)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS playlist_items (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, playlist_id BIGINT NOT NULL, song_id BIGINT NOT NULL,
 position INT NOT NULL, added_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 UNIQUE(playlist_id,song_id), INDEX ix_personal_order(playlist_id,position,id),
 FOREIGN KEY(playlist_id) REFERENCES playlists(id) ON DELETE CASCADE,
 FOREIGN KEY(song_id) REFERENCES songs(id)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS server_playlist (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, song_id BIGINT NOT NULL UNIQUE,
 position INT NOT NULL, added_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 INDEX ix_server_order(position,id), FOREIGN KEY(song_id) REFERENCES songs(id)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS play_history (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, song_id BIGINT NOT NULL, user_id BIGINT NULL,
 playback_type VARCHAR(8) NOT NULL DEFAULT 'SHARED',
 playback_session_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
 played_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 INDEX ix_history_song(song_id), INDEX ix_history_user(user_id),
 FOREIGN KEY(song_id) REFERENCES songs(id), FOREIGN KEY(user_id) REFERENCES users(id),
 CHECK(playback_type IN ('PERSONAL','SHARED'))
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS playlist_lock (id INT PRIMARY KEY) ENGINE=InnoDB;
INSERT IGNORE INTO playlist_lock(id) VALUES(1);
