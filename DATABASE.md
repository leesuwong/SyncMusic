# 데이터베이스와 이전

DB 이름은 syncmusic. MySQL 접근은 TCP 서버만 수행하며 클라이언트에는 DB 계정이 필요 없습니다. 실제 운영 DB는 이 작업에서 마이그레이션하거나 초기화하지 않았습니다.

## 신규 설치

1. MySQL 관리자 계정으로 schema.sql을 실행해 빈 스키마를 만듭니다.
2. 환경변수 또는 db.properties에 DDL 권한이 있는 임시 마이그레이션 계정을 지정합니다.
3. `migrate-db.cmd`를 실행합니다. Flyway V1/V2/V3가 테이블을 생성하고 이력을 기록합니다.
4. 서버 실행에는 SELECT, INSERT, UPDATE, DELETE만 가진 syncmusic_app 계정을 사용합니다. DB 비밀번호를 소스 코드에 넣지 않습니다.

```sql
CREATE USER IF NOT EXISTS 'syncmusic_app'@'localhost' IDENTIFIED BY '여기에_새_비밀번호';
GRANT SELECT, INSERT, UPDATE, DELETE ON syncmusic.* TO 'syncmusic_app'@'localhost';
```

## 기존 버전 업그레이드

서버를 종료하고 먼저 전체 백업을 만듭니다. MySQL bin 경로에서 다음 명령을 실행하면 -p가 비밀번호를 별도로 묻습니다. 백업에 바이너리와 계정 해시가 있으므로 Git/배포 ZIP에 넣지 않습니다.

```powershell
mysqldump -u root -p --single-transaction --hex-blob --routines --triggers --result-file=syncmusic-before-v2.sql syncmusic
```

기존 8개 테이블(users, songs, song_files, playlists, playlist_items, server_playlist, play_history, playlist_lock)과 songs의 source/external_id가 있는 버전만 `migrate-db.cmd --baseline-existing`로 baseline 1을 등록합니다. 더 오래된 버전은 migrations의 이전 SQL을 검토하여 Audius 지원 스키마까지 먼저 올립니다. Flyway clean은 금지되어 있습니다. 서버는 실행 시 validate만 하고 임의로 DB를 변경하지 않습니다.

V2는 rooms, room_playlist_items, auth_sessions와 play_history.room_id·인덱스를 추가합니다. 기존 server_playlist는 기본 방으로 복사하고 원본도 보존합니다. 재시작 시 목록/방 설정은 불러오되 음악은 정지 상태입니다. V3는 user_uploads를 추가합니다. 과거 파일에는 업로더 정보가 없으므로 새 제한에 소급 배정하지 않습니다.

복구가 필요하면 서버를 정지하고 백업을 별도 스키마에 복원해 행 수·음악 해시를 확인한 후 연결 설정을 전환하세요. 실패했다고 운영 스키마를 무조건 삭제하거나 Flyway 이력을 수동 수정하지 않습니다.

## 저장 데이터

| 테이블 | 내용 |
|---|---|
| users | 계정, 닉네임, salt 포함 PBKDF2 해시 |
| songs | 제목·가수·파일명·SHA-256·길이·크기·LOCAL/AUDIUS·external_id |
| song_files | 로컬 음악 원본 LONGBLOB, song_id PK/FK |
| playlists / playlist_items | 사용자 소유 개인 목록·순서, 소유권 서버 검사 |
| rooms / room_playlist_items | 방장 user ID·권한·셔플·반복·설정 revision, 방별 곡 순서 |
| play_history | 재생 종류·사용자·방·시각·고유 playback_session_id |
| auth_sessions | resume 토큰 해시·만료·현재 방 |
| user_uploads | 업그레이드 이후 계정별 업로드 곡 소유 기록 |
| server_playlist / playlist_lock | 기존 전역 목록 보존 및 호환 |

PC의 절대 파일 경로는 저장하지 않습니다. 온라인 곡은 메타데이터만 저장합니다. 개인 목록에서 삭제해도 다른 사람이나 기록이 참조하는 음악 바이너리는 삭제하지 않습니다. 업로드 용량은 개인 목록 삭제만으로 회수되지 않습니다.

HikariCP 기본 최대 8개, 최소 1개, 연결 대기 3초, 누수 감지 20초. PreparedStatement/try-with-resources, 순서 변경 트랜잭션, 방 행 잠금, 방 설정 optimistic revision을 사용합니다. 다운로드는 256KiB SUBSTRING 청크를 읽고 DB 커넥션을 반환한 다음 네트워크로 씁니다. max_allowed_packet은 파일 상한보다 크게(예: 128MiB) 설정합니다. DB 세션은 UTC, 일·주 차트 경계는 Asia/Seoul입니다.

```mermaid
erDiagram
 users ||--o{ playlists : owns
 playlists ||--o{ playlist_items : contains
 songs ||--o{ playlist_items : appears
 songs ||--o| song_files : stores
 users ||--o{ rooms : hosts
 rooms ||--o{ room_playlist_items : contains
 songs ||--o{ room_playlist_items : appears
 songs ||--o{ play_history : counted
 users ||--o{ auth_sessions : authenticates
 users ||--o{ user_uploads : uploads
 songs ||--o{ user_uploads : attributed
```
