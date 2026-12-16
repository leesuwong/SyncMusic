CREATE TABLE IF NOT EXISTS sm10_blocks (
 viewer CHAR(64) NOT NULL, target CHAR(64) NOT NULL,
 PRIMARY KEY(viewer,target)
);
CREATE TABLE IF NOT EXISTS sm10_reports (
 id BIGINT AUTO_INCREMENT PRIMARY KEY,
 room_id VARCHAR(36) NOT NULL, room_title VARCHAR(40) NOT NULL,
 reporter CHAR(64) NOT NULL, target CHAR(64) NOT NULL, target_user BIGINT,
 target_name VARCHAR(18) NOT NULL, reason VARCHAR(40) NOT NULL,
 evidence VARCHAR(1000), created_ms BIGINT NOT NULL, reviewed BOOLEAN NOT NULL DEFAULT FALSE,
 INDEX report_by_date(reporter,created_ms), INDEX report_queue(reviewed,id)
);
