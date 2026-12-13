-- 기존 음악/계정/목록/재생 기록을 유지하고 인터넷 음악 식별 정보만 추가합니다.
USE syncmusic;
DELIMITER //
DROP PROCEDURE IF EXISTS syncmusic_audius_migrate//
CREATE PROCEDURE syncmusic_audius_migrate()
BEGIN
 IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='songs' AND column_name='source') THEN
  ALTER TABLE songs ADD COLUMN source VARCHAR(16) NOT NULL DEFAULT 'LOCAL';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='songs' AND column_name='external_id') THEN
  ALTER TABLE songs ADD COLUMN external_id VARCHAR(32) NULL;
 END IF;
END//
CALL syncmusic_audius_migrate()//
DROP PROCEDURE syncmusic_audius_migrate//
DELIMITER ;
