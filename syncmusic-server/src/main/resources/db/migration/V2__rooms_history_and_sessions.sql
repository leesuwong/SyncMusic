CREATE TABLE rooms (
 id VARCHAR(36) CHARACTER SET ascii PRIMARY KEY, name VARCHAR(40) NOT NULL UNIQUE,
 owner_user_id BIGINT NULL, control_mode VARCHAR(8) NOT NULL DEFAULT 'HOST',
 shuffle BOOLEAN NOT NULL DEFAULT FALSE, repeat_mode VARCHAR(8) NOT NULL DEFAULT 'OFF',
 revision BIGINT NOT NULL DEFAULT 0, created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 FOREIGN KEY(owner_user_id) REFERENCES users(id) ON DELETE SET NULL
) ENGINE=InnoDB;
CREATE TABLE room_playlist_items (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, room_id VARCHAR(36) CHARACTER SET ascii NOT NULL,
 song_id BIGINT NOT NULL, position INT NOT NULL, added_by BIGINT NULL,
 added_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 UNIQUE(room_id,song_id), INDEX ix_room_order(room_id,position,id),
 FOREIGN KEY(room_id) REFERENCES rooms(id) ON DELETE CASCADE,
 FOREIGN KEY(song_id) REFERENCES songs(id), FOREIGN KEY(added_by) REFERENCES users(id) ON DELETE SET NULL
) ENGINE=InnoDB;
INSERT INTO rooms(id,name,control_mode) VALUES('00000000-0000-0000-0000-000000000001','기존 공유 음악방','HOST');
INSERT INTO room_playlist_items(room_id,song_id,position,added_at)
 SELECT '00000000-0000-0000-0000-000000000001',song_id,position,added_at FROM server_playlist;
ALTER TABLE play_history ADD COLUMN room_id VARCHAR(36) CHARACTER SET ascii NULL,
 ADD CONSTRAINT fk_history_room FOREIGN KEY(room_id) REFERENCES rooms(id) ON DELETE SET NULL,
 ADD INDEX ix_history_period(played_at,song_id), ADD INDEX ix_history_personal(user_id,playback_type,played_at);
UPDATE play_history SET room_id='00000000-0000-0000-0000-000000000001' WHERE playback_type='SHARED';
CREATE TABLE auth_sessions (
 token_hash CHAR(64) CHARACTER SET ascii PRIMARY KEY, user_id BIGINT NOT NULL,
 room_id VARCHAR(36) CHARACTER SET ascii NULL, expires_at TIMESTAMP(3) NOT NULL,
 INDEX ix_sessions_expiry(expires_at), FOREIGN KEY(user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB;
-- 기존 '좋아하는 곡' 개인 목록이 이미 소유권/중복 제약을 제공하므로 테이블을 중복 생성하지 않습니다.
