-- migrate-v1-to-v2.sql -> schema.sql -> 이 파일 순서로 실행합니다.
USE syncmusic;
DELIMITER //
DROP PROCEDURE IF EXISTS syncmusic_finish_v2//
CREATE PROCEDURE syncmusic_finish_v2()
BEGIN
 IF NOT EXISTS(SELECT 1 FROM information_schema.key_column_usage WHERE table_schema=DATABASE() AND table_name='play_history' AND column_name='user_id' AND referenced_table_name='users') THEN
  ALTER TABLE play_history ADD CONSTRAINT fk_history_user_v2 FOREIGN KEY(user_id) REFERENCES users(id);
 END IF;
END//
CALL syncmusic_finish_v2()//
DROP PROCEDURE syncmusic_finish_v2//
DELIMITER ;
