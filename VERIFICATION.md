# 기능별 검증 결과 — 2026-11-27

## 최종 결과

JDK 17.0.21.1, JavaFX 17.0.12, Maven 3.9.9, Windows 11, 별도 MySQL 8.0 테스트 인스턴스에서 **85개 발견 / 83개 성공 / 실패 0 / 오류 0 / 2개 건너뜀**, BUILD SUCCESS입니다. 마지막 수정인 홈 화면 겹침 해결까지 포함한 clean 빌드입니다. 최종 회귀 실행 시간은 2분 50초였습니다.

외부 Audius는 별도 JVM에서 실제 검색·재생 검사 **1개 성공**을 확인했습니다. 해당 실행에는 RequestLimitsTest 3개도 포함되어 4개가 통과했습니다. 최종 clean 회귀에서는 외부 서비스 옵션을 끄므로 Audius 1개가 건너뜁니다. Docker/Testcontainers 1개는 실행하지 못했습니다. 서로 다른 실행의 중복 테스트를 합산해 87개 성공 등으로 표시하지 않습니다.

실제 실행한 Maven 인수:

```powershell
# JAVA_HOME=JDK 17, 테스트 DB URL/계정은 프로세스 환경변수로 전달
.\mvnw.cmd '-Dmaven.repo.local=C:/Users/igeon/Documents/Codex/2026-11-24/dl/work/m2' -Dsyncmusic.mysql=true -Dsyncmusic.desktop=true -Dsyncmusic.load=true clean verify
# 외부 Audius 별도 실행 (최종 화면 겹침 수정 전, 네트워크·재생 코드 동일)
.\mvnw.cmd '-Dmaven.repo.local=C:/Users/igeon/Documents/Codex/2026-11-24/dl/work/m2' -Dsyncmusic.mysql=true -Dsyncmusic.audius=true -Dtest=AudiusDesktopTest,RequestLimitsTest verify
```

테스트 DB는 localhost:33317/syncmusic_test, 운영 DB와 분리했습니다. MigrationPreservationTest만 같은 테스트 인스턴스에 무작위 이름의 임시 스키마를 생성하고 자신이 생성한 스키마만 삭제합니다. 실제 운영 DB의 Flyway 업그레이드는 수행하지 않았습니다.

## 자동 검사 구성

| 클래스 | 발견 | 성공 | 건너뜀 |
|---|---:|---:|---:|
| AudiusClientTest | 4 | 4 | 0 |
| AudiusDesktopTest | 1 | 0 | 1 |
| ChartServiceTest | 2 | 2 | 0 |
| ChatPolicyTest | 2 | 2 | 0 |
| CommandHandlersTest | 2 | 2 | 0 |
| ContainerMySqlTest | 1 | 0 | 1 |
| DesktopSmokeTest | 1 | 1 | 0 |
| LoadTest | 1 | 1 | 0 |
| LocalTrackTest | 1 | 1 | 0 |
| MetricsTest | 1 | 1 | 0 |
| MigrationPreservationTest | 1 | 1 | 0 |
| MySqlIntegrationTest | 21 | 21 | 0 |
| PersonalLibraryTest | 3 | 3 | 0 |
| PlaybackClockTest | 3 | 3 | 0 |
| PlaybackQueueTest | 2 | 2 | 0 |
| PlaybackStateTest | 2 | 2 | 0 |
| ProtocolSafetyTest | 4 | 4 | 0 |
| ReconnectPolicyTest | 1 | 1 | 0 |
| RequestLimitsTest | 3 | 3 | 0 |
| RoomTest | 5 | 5 | 0 |
| ServerIntegrationTest | 17 | 17 | 0 |
| TlsIntegrationTest | 4 | 4 | 0 |
| WireTest | 3 | 3 | 0 |

각 메서드에 여러 동작 검증이 포함됩니다. [정제된 결과 JSON](docs/reports/tests.json)에 메서드별 결과를 제공합니다. 비밀번호나 환경변수가 포함될 수 있는 원본 Surefire XML은 배포하지 않습니다.

## 실제 확인한 동작

| 범위 | 확인한 내용 |
|---|---|
| 채팅 | 실제 JavaFX 두 창의 긴 한글·공백 없는 문자열·URL·이모지·줄바꿈, 초과 입력 보존, UTF-8 프레임 분할/병합, TLS 채팅 |
| 방과 권한 | 방별 채팅/목록/재생 독립, 인증 user ID 기준 방장, 양도·직접 퇴장·강제 퇴장·설정, 30초 안 복귀와 **실제 30초 경과 후 권한 이전** |
| 공유 재생 | 파일 READY 후 예약 시작, 늦은 입장, pause/resume/seek 중복 집계 방지, 자동 다음 곡·중복 NEXT 방지 |
| 개인 재생 | 마이페이지에서 자동 개인 재생, 공유 출력 중지, 친구 재생·채팅 유지, 함께 듣기 복귀, 개인 하단/확장 제어 규칙 |
| 목록·DB | 파일 추가·중복 방지·삭제·드래그 순서·동시 편집·SQL 실패 롤백, 방/목록 재시작 복구, 개인정보 소유권, 좋아하는 곡 명령의 비공개·중복 방지 |
| 바이너리 | TCP 업로드/다운로드 원본 SHA-256, BLOB 유지, 캐시, 잘못된 해시·과대 파일·미인증·중단 전송 거부, 사용자 업로드 용량 제한과 롤백 |
| 인증·재접속 | salt 해시, 예전 비밀번호 해시의 성공 로그인 시 업그레이드, resume 토큰 해시·만료·일회용 회전, 서버 재시작 후 자동 복귀·방 복구, 재접속 해제 |
| TLS | 제어·파일 채널 정상 왕복, 공개 인증서만으로 신뢰, 미신뢰/SAN 불일치/만료 거부, 외부 평문 거부 |
| 마이그레이션 | 기존 스키마의 계정 해시·BLOB·개인/전역 목록·재생 이력 보존, 기본 방 복사, 두 번째 실행의 안전성 |
| 순위·홈 | 세션당 집계, 개인/공유 통합·안정적 동점 순서, 기간 경계와 캐시 무효화, 홈 데이터/화면 이동 |
| 동시성·지표 | A방 DB 작업을 멈춰도 B방 채팅 진행, bounded 큐/프로토콜 거부, 지표 생성, 10·50·100명 실소켓 부하 오류 0 |
| UI | 1400×920와 1140×800, 개인/방 제어·저장/이름/목록 대화상자·애니메이션·빠른 페이지 전환, 초기 홈 겹침 회귀 검사 |

## 채팅 잘림 원인과 해결

기존 앱을 실행해 채팅을 60건 넣었을 때 `LEGACY_CHAT_TRUNCATES_INSIDE_MESSAGE=true`와 단일 줄 입력을 재현했습니다. 원인은 전체 TextArea 문자열이 50,000자를 넘으면 `deleteText(0,10000)`으로 메시지 중간까지 삭제하는 방식이었습니다. 기존 Wire의 UTF-8 바이트 길이와 readFully는 정상으로 확인했으며 TCP 분할을 원인으로 단정하지 않았습니다.

ChatController/FXML에서 가변 높이 ListView와 메시지 객체를 사용하고 최근 500건을 메시지 단위로 제거합니다. 입력은 TextArea, Enter 전송/Shift+Enter 줄바꿈이며 1,000 Unicode 코드 포인트를 초과하면 안내하고 원문을 유지합니다. 전송 확인 전 입력을 지우지 않습니다. 서버는 송신자와 메시지 ID를 확정합니다. [화면 비교](docs/UI_COMPARISON.md)에 수정 전·후와 긴 채팅 캡처를 제공합니다.

## Audius와 실제 화면

실제 공개곡 검색 → 개인 스트리밍 → 45초 탐색 → 개인 목록 저장 → 두 JavaFX 창의 공유 스트리밍 → 90초 탐색 → 일시정지/재개 → 서버 재시작 후 메타데이터 보존을 확인했습니다. 인터넷 곡은 songs에 저장되고 song_files BLOB은 생성하지 않습니다. 700ms 미만 위치 차이 검사는 해당 로컬 환경의 MediaPlayer 검사 허용치이며 인터넷 성능 보장이 아닙니다. 사람의 음질 청취 평가도 아닙니다. `docs/audius-search.png`는 이전 기능 구현 때의 참고 화면이며 최신 재실행 캡처로 표시하지 않습니다.

Windows 배포본에 포함한 JDK 17 런타임·JAR·라이브러리만 사용해 JavaFX Stage를 실제 생성했습니다. `PORTABLE_RUNTIME_UI_PASS`, exit 0을 확인하고 [캡처](docs/portable.png)를 검토했습니다. 발견한 초기 홈 문구 겹침은 페이지 전환 대상 누락을 고쳐 최종 clean 회귀에서도 확인했습니다. CMD 더블클릭과 다른 PC 실행은 별도 수동 검증이 필요합니다.

## 커버리지

[JaCoCo HTML](docs/reports/coverage/index.html)은 최종 clean 회귀의 실제 보고서입니다. 이번 보고서에 별도 Audius 실행 자료를 섞지 않았고 class/execution mismatch 경고가 없습니다. 전체 라인 수 대비 비율이며 높은 비율이나 완전한 검증을 주장하지 않습니다.

| 항목 | 실행 / 전체 | 비율 |
|---|---:|---:|
| INSTRUCTION | 24550 / 30460 | 80.6% |
| BRANCH | 1763 / 2860 | 61.6% |
| LINE | 4742 / 6019 | 78.8% |
| METHOD | 712 / 896 | 79.5% |

## 실패 후 수정한 내용과 한계

- 개발 중 JDK 25에서 Windows 소켓/JavaFX 관련 `EXCEPTION_INVALID_HANDLE` 종료가 관찰됐습니다. 환경 의존 문제로 기록하며 일반적인 JDK 결함으로 단정하지 않습니다. JDK 17의 최종 전체 검사는 통과했습니다.
- 비밀번호 연산 강화 후 부하 검사 로그인 준비가 길어져 테스트 클라이언트 heartbeat 시작 시점을 앞당겼습니다. 실제 MusicClient는 연결 직후 heartbeat를 시작합니다. 실패 검사를 삭제하지 않았습니다.
- 초기 portable 런타임의 java.scripting 누락으로 FXML 실행이 실패했습니다. 모듈을 포함해 재생성한 뒤 실제 Stage 실행을 확인했습니다. jpackage EXE 생성은 환경의 쓰기 검사 실패로 미완료이며 jlink+CMD ZIP을 제공합니다.
- Docker/Compose/Testcontainers·GitHub Actions 실행, 실제 다른 PC/같은 Wi-Fi/다른 Wi-Fi, 공유기 설정은 미검증입니다. 구성 파일이 있다는 사실을 성공 실행으로 취급하지 않습니다.
- 장시간 부하, TLS 100명 부하, 느린 수신자·대규모 동시 재접속, 패킷 손실, 실제 음향 출력의 시간 차이, 모든 코덱/외부 곡/화면 배율은 미검증입니다. 부하 측정은 [PERFORMANCE.md](PERFORMANCE.md)를 참고하세요.
- 전체 Handler/Controller 분리, 세부 SQL 시간·오디오 출력 drift 지표와 일부 로그 정리는 남아 있습니다. 기능 검증 통과가 전체 지시서 완료를 의미하지 않습니다.
