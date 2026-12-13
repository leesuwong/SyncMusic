-- v1의 공유 목록/재생 기록/곡 ID를 보존하는 마이그레이션입니다.
-- 이 파일 실행 뒤 프로젝트 루트의 schema.sql을 실행하세요.
-- 기존 로컬 파일 바이트는 DB에 없으므로 같은 파일을 다시 등록해야 합니다.
USE syncmusic;
DELIMITER //
DROP PROCEDURE IF EXISTS syncmusic_migrate_v2//
CREATE PROCEDURE syncmusic_migrate_v2()
BEGIN
 IF EXISTS(SELECT 1 FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='playlist_items')
 AND NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='playlist_items' AND column_name='playlist_id') THEN
  RENAME TABLE playlist_items TO server_playlist;
 END IF;
 IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='songs' AND column_name='file_size') THEN
  ALTER TABLE songs ADD COLUMN file_size BIGINT NOT NULL DEFAULT 0, ADD COLUMN mime_type VARCHAR(100) NULL;
 END IF;
 IF EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='play_history' AND column_name='play_token') THEN
  ALTER TABLE play_history CHANGE COLUMN play_token playback_session_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL;
 END IF;
 IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='play_history' AND column_name='playback_type') THEN
  ALTER TABLE play_history ADD COLUMN user_id BIGINT NULL, ADD COLUMN playback_type VARCHAR(8) NOT NULL DEFAULT 'SHARED', ADD INDEX ix_history_user(user_id);
 END IF;
END//
CALL syncmusic_migrate_v2()//
DROP PROCEDURE syncmusic_migrate_v2//
DELIMITER ;
-- users 생성과 나머지 테이블 생성은 schema.sql에서 수행합니다.
-- 기존 play_history.user_id FK 추가는 migrate-v2-finish.sql에서 수행합니다.
