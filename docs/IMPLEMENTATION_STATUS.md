# 고도화 작업 진행 상태 — 2026-11-27

기준 지시서는 [FINAL_SPEC.md](FINAL_SPEC.md)입니다. 기존 앱을 확장했으며 기준 버전은 Git 0b6a0a7 및 별도 원본 ZIP에 보존했습니다. 이번 결과물은 실행·검증 가능한 구현분이며 **전체 지시서 완료 상태는 아닙니다**.

| 단계 | 구현 및 실제 검증 | 남은 작업 |
|---|---|---|
| 기존 버전·채팅 | 원인 재현, 메시지 단위 ListView, Unicode/줄바꿈/스크롤/ack 입력 보존, 실제 두 창 | 더 다양한 DPI·저사양 PC 장시간 조작 |
| 모듈·패턴·UI 구조 | common/server/client/tests, Dispatcher/Handler, Repository, 재생 State/Strategy, 이벤트 구독, Chat/Home/RoomControls/Search/Settings FXML | MusicServer와 SyncMusicApp의 남은 인증·방·개인목록·플레이어 로직 전체 분리, 일부 로깅 통일 |
| DB·이전 | HikariCP, Flyway V1~V3, 트랜잭션·잠금·revision, BLOB 및 기존 계정/목록/이력 보존 검사 | 사용자 운영 DB의 일회성 백업·마이그레이션 적용 |
| 방·재생·홈·차트 | ID 방장·권한·양도·퇴장·30초 유예, 독립 방 목록, 개인/공유 분리, 셔플/반복, 홈·일/주/전체 차트, 좋아하는 곡 | 외부 환경 사용성 검사 |
| 네트워크·보안 | 두 채널 TLS, SAN/신뢰/만료, v6 Envelope, resume 재접속, bounded 큐·방별 작업, 요청 제한·업로드 quota·PBKDF2 업그레이드 | 느린 수신자/대규모 재접속/패킷 손실 추가 실험 |
| 캐시·지표·부하 | Caffeine, Micrometer/JVM/Hikari/파일/요청 지표, 10·50·100명 실소켓 부하 오류 0 | SQL별 시간, 실제 오디오 출력 drift, 장시간/TLS 부하 |
| 배포·문서 | 런타임 포함 Windows CMD ZIP 실제 GUI 실행, SQL/config 예시, IntelliJ 구성, Docker/CI 코드, 한국어 설계·검증·성능·보안 문서 | jpackage EXE·Docker/Testcontainers·GitHub Actions 실제 실행, 두 실제 PC 외부 접속 |

최종 clean 회귀는 **85개 발견 / 83개 성공 / 실패 0 / 오류 0 / 2개 미실행**입니다. 외부 Audius 실재생 1개는 별도 JVM에서 성공했습니다. 마지막 UI 수정 이후 로컬 전체 회귀를 다시 수행했습니다. 원시 결과 및 범위는 [VERIFICATION.md](../VERIFICATION.md), 성능은 [PERFORMANCE.md](../PERFORMANCE.md)에 기록합니다.

사용자 운영 DB를 테스트하지 않았고, 이번 Flyway 이전도 적용하지 않았습니다. 기존 DB를 삭제하거나 새 테스트 데이터로 바꾸지 않았습니다. 네트워크 장비와 실제 방화벽 설정도 변경하지 않았습니다. 외부 연결 방법과 수동 확인 항목은 [DEPLOYMENT.md](../DEPLOYMENT.md)를 참고하세요.

주요 수정 클래스: MusicServer/MusicClient/SyncMusicApp, ChatController·HomeController·RoomControlsController·SearchController·SettingsController, CommandDispatcher와 실제 Handler, PlaybackQueue·PlaybackStateMachine, JdbcRoomRepository/InMemoryRoomRepository, JdbcSessionRepository, DBConnection/Migrations, PasswordHash/UserDAO/SongFileDAO, RequestLimits, ServerMetrics, Transport/Envelope/Wire, FileTransferServer, ClientMain.

GitHub 저장소와 공개 배포는 생성하지 않았습니다. 제공한 workflow는 향후 사용자가 저장소에 push/tag할 때 실행되는 설정입니다. 원본 SyncMusic-Midnight-MySQL.zip과 2.0.0 결과물을 혼동하지 않도록 버전 파일명으로 배포합니다.
