-- 신규 설치에서 MySQL 관리자 계정으로 실행합니다. 기존 syncmusic 데이터는 삭제하지 않습니다.
CREATE DATABASE IF NOT EXISTS syncmusic CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
-- 테이블은 Flyway V1/V2/V3에서 생성합니다. 이 파일 실행 후 DDL 권한 계정으로 migrate-db.cmd 실행.
-- 기존 앱의 8개 테이블이 이미 있으면 백업 후 migrate-db.cmd --baseline-existing 실행.
-- 실제 계정/비밀번호는 db.properties(배포/커밋 제외) 또는 환경변수로 설정합니다.
