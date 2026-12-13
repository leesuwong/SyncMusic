# SyncMusic 4단계 — 좋아요 및 좋아하는 곡

2026-11-28 · Java 17 / JavaFX / TCP / MySQL 유지

## 구현

- 기존 `좋아하는 곡` 개인 목록을 사용자별 좋아요 저장소로 재사용. 하트 등록·취소, 등록 날짜, 재로그인 후 복구.
- 공통 FavoriteState가 홈·최근 음악·검색·차트·함께 듣기·개인/공유 목록·좋아하는 곡·하단 바의 하트를 동기화한다. 로컬 음악은 DB ID, Audius는 외부 ID로 동일 곡을 식별한다.
- 빠른 클릭은 요청을 하나씩 처리하며 최종 의도로 합친다. 낙관적 표시 후 실패 시 확정 상태로 복구하고, 응답 시간 초과에는 다시 조회한다. 로그인/재연결 시 서버 상태를 재조회한다.
- 하트 ScaleTransition은 기존 애니메이션 ON/OFF 정책을 따른다.
- 전용 좋아하는 곡 화면: 하트 배너, 실제 곡 수, 전체/랜덤 개인 재생, 검색, 최근 추가/제목/가수 정렬, 52px 커버와 76px 행, 시간·등록 날짜·하트·더보기. 내부 스크롤, 빈 상태, 6개 Glass 테마.
- 더보기의 개인 목록 저장과 명시적 음악방 공유를 기존 흐름에 연결. 좋아요 자체는 방 재생이나 재생 횟수를 변경하지 않는다.

## DB와 통신

새 테이블·마이그레이션 없음. 기존 `playlists(user_id,name)`와 `playlist_items(playlist_id,song_id)` 중복 방지 제약, 외래 키, `added_at`을 그대로 사용한다. 기존 좋아요와 등록 날짜를 유지한다. DAO는 PreparedStatement, 자원 해제, 사용자/목록 행 잠금과 트랜잭션을 사용한다. 사용자 ID는 인증된 TCP 세션에서만 얻는다.

- `FAVORITES`: 현재 사용자 목록과 등록 시간 조회.
- `SET_FAVORITE`: name에 음악 ID, text에 명시적 true/false, requestId로 응답 연결.
- 기존 `FAVORITE`는 호환을 위해 중복 없는 등록으로 유지.
- Audius 검색 결과는 기존 `IMPORT_ONLINE`으로 서버에서 메타데이터를 확인한 뒤 저장. 음악 파일/재생 요청을 좋아요 저장에 사용하지 않는다.
- 다른 PC에서는 기존 로그인 세션을 종료한 뒤 같은 계정으로 로그인하면 복구된다. 기존 동일 계정 동시 로그인 제한을 유지한다.

## 변경 파일

| 파일 | 역할 |
| --- | --- |
| common/.../model/FavoriteEntry.java | 음악·좋아요 등록 시간 DTO |
| server/.../db/FavoriteDAO.java | 기존 DB 기반 좋아요 조회·등록·취소 |
| server/.../db/MusicStore.java, JdbcMusicStore.java | DAO 연결 |
| server/.../MusicServer.java | 인증, 요청 처리, 응답·기존 목록 수정 동기화 |
| client/.../ui/FavoriteState.java | 공통 상태, 요청 순서, 오류 복구, 하트 표시 |
| client/.../controller/FavoritesController.java | 전용 좋아하는 곡 화면 |
| client/.../SyncMusicApp.java | 페이지·검색·차트·목록·개인 재생바 연결 |
| client/.../controller/HomeController.java, RoomControlsController.java | 홈·최근·공유 플레이어 하트 |
| client/.../resources/syncmusic/midnight.css | 테마 토큰 기반 화면 스타일 |
| integration-tests/.../FavoriteStorageTest.java | 실제 MySQL 동시 쓰기·무결성 |
| integration-tests/.../MySqlIntegrationTest.java | 실제 TCP 권한·중복·재로그인 |
| integration-tests/.../FavoriteViewChecks.java, DesktopSmokeTest.java | 실제 두 JavaFX 클라이언트와 화면 검증 |

위 경로의 common/server/client/integration-tests는 각각 syncmusic-common/syncmusic-server/syncmusic-client/syncmusic-integration-tests 모듈이며 Java 코드는 src/main/java/syncmusic, 테스트는 src/test/java/syncmusic 아래에 있다.

## 실제 검증

운영 DB 대신 격리된 `127.0.0.1:33317/syncmusic_test`를 사용했다.

`mvnw.cmd -Dsyncmusic.mysql=true -Dsyncmusic.desktop=true verify`

BUILD SUCCESS: 92개 중 89개 통과, 실패·오류 0, 선택 실행 3개 제외(AudiusDesktopTest, ContainerMySqlTest, LoadTest). JDBC/MySQL, TCP, TLS, 방 동기화·권한·채팅, 개인/공유 재생, 기존 홈/테마 회귀 검증을 포함한다.

이번 단계에서 확인한 항목:

- MySQL 16개 동시 등록 요청: 한 행, 기존 등록 시간 유지.
- 다른 사용자 데이터 분리, 잘못된 사용자/음악 거부, 반복 취소 및 중복 requestId 처리.
- 실제 새 TCP 로그인 세션에서 같은 계정의 좋아요 복구.
- 하트 빠른 3회 조작 후 최종 상태와 DB 일치. 다른 계정의 좋아요는 변경되지 않음.
- 좋아요 전후 play_history 개수 불변.
- 로컬 및 Audius 메타데이터 저장·조회와 외부 ID 상태 일치.
- 서버 오류 응답을 주입하여 클라이언트 낙관적 상태 복구 검증.
- 검색, 정렬, 하단/목록 하트 동기화, 개인 재생, 6개 테마 및 축소 창 캡처.

로그: `docs/favorites-v4/tests.txt`, `docs/favorites-v4/ui-tests.txt`.
실제 실행 캡처: `docs/favorites-v4/favorites-midnight.png`, 각 테마 이미지 및 `favorites-compact.png`.

## 실행

IntelliJ에서 이 프로젝트 루트 pom.xml을 열고 JDK 17로 Maven을 다시 불러온다. 기존 서버 실행 구성과 클라이언트 실행 구성을 각각 실행한다. 운영 MySQL 설정은 기존 설정을 유지한다. 사이드바의 **좋아하는 곡**으로 이동한다. 새 좋아요 테이블 생성 명령은 필요 없다. 서버와 클라이언트 모두 이번 코드로 빌드해야 한다.

## 남은 검증 범위

실시간 Audius 서비스의 검색→메타데이터 가져오기→좋아요를 이번 실행에서 외부 서비스로 종단 검증하지 않았다. 기존 Audius 단위 테스트와 Audius 메타데이터 DB/상태 테스트는 통과했다. Docker 환경 및 부하 테스트는 선택 실행을 하지 않았다. 운영 DB, C:/Tcpip 사본 및 이전 배포 ZIP은 변경하지 않았다.

최종 UI 보완 후 재검증: DesktopSmokeTest 1개 통과, BUILD SUCCESS. 실제 창 크기 변경을 기다린 뒤 1060×760 축소 화면을 캡처했다. 마지막 실행의 JaCoCo 누적 데이터 일부가 이전 클래스와 달라 커버리지 경고가 있었으며, 이 보고서는 커버리지 비율을 주장하지 않는다. 테스트 실패나 컴파일 오류는 없다.
