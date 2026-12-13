# SyncMusic 7단계 — 최종 기능 테스트 및 안정화

검증일: 2026-11-29. 대상: `outputs/SyncMusic-Midnight-MySQL`.
기존 단계의 검증 기록과 테스트를 재사용하고, 누락되어 있던 작은 창·화면별 테마·배율·외부 연동 검증을 추가했습니다. 새 제품 기능이나 라이브러리는 추가하지 않았습니다.

## 발견하여 수정한 오류

1. **1280×720에서 재생바 하단 잘림**: 중앙 컨테이너와 사이드바의 최소 높이가 창보다 커져 재생바의 아래쪽이 약 33px 넘어갔습니다. 중앙 루트의 최소 높이를 해제하고 사이드바를 기존 스타일을 유지한 스크롤 영역으로 감쌌습니다. 창 최소 높이는 720px로 맞췄습니다.
2. **720px 함께 듣기 제목·방 이름 겹침**: 방 목록/내부를 담는 StackPane의 최소 높이를 0으로 고정해, 실제 방 패널이 할당 영역 위로 확장됐습니다. 계산된 최소 높이를 사용하여 외부 ScrollPane이 스크롤하도록 수정했습니다. 제목과 방 정보의 겹침 방지 및 스크롤 후 채팅 입력창의 창 내부 배치를 검사합니다.
3. **테스트 WAV 생성기의 정수 오버플로**: 60초 테스트 파일의 `44100 * millis`가 int 범위를 넘었습니다. long 연산으로 수정했습니다. 제품의 음악 처리 로직과는 별개입니다.

검증 도구의 캡처가 페이지 전환 완료를 기다리도록 수정했습니다. 초기 캡처에 이전 화면이 섞인 결과를 최종 증거로 사용하지 않습니다.

## 변경 파일

- `syncmusic-client/src/main/java/syncmusic/SyncMusicApp.java`: 작은 창의 최소 크기·사이드바 스크롤·중앙 크기 제한·음악방 패널 최소 높이.
- `syncmusic-integration-tests/src/test/java/syncmusic/ScreenAuditTest.java`: 13개 실제 화면, 6개 테마, 두 크기, 전체 화면, 배율, 재생바 및 제목·채팅 입력창 경계 검사.
- `syncmusic-integration-tests/src/test/java/syncmusic/TestDatabase.java`: 긴 테스트 WAV의 샘플 수 계산 수정.
- 이 보고서, README 링크, `docs/stage7/` 검증 자료.

서버·DB 스키마·계정 데이터·음악 재생 프로토콜·인증 정책은 수정하지 않았습니다. 테스트는 이름이 `syncmusic_test`인 격리 MySQL에만 연결했습니다.

## 화면 및 디자인 검증 방식

실제 JavaFX 앱과 TCP 서버를 실행하고 로그인·회원가입·재설정·홈·음악방 목록·함께 듣기·좋아하는 곡·음악 검색·인기 차트·마이페이지·최근 음악·재생목록·설정을 캡처했습니다. 인증 화면은 별도의 미니멀 디자인과 불투명한 입력창을 유지합니다.

- 6개 테마 × 13개 화면 × 1280×720 / 1920×1080: 156개 조합.
- 크기는 **JavaFX 창의 논리적 크기**입니다. 모니터의 물리 해상도를 1280×720로 바꿨다는 뜻이 아닙니다.
- 현재 환경의 네이티브 출력 배율은 1.5입니다. OS 배율 설정을 변경하지 않았습니다.
- 100%·125% 검증은 별도 JVM에서 `glass.win.uiScale=1.0`, `1.25`를 지정한 JavaFX 렌더링 검증입니다. 13개 화면과 전체 화면을 확인하며, 각 실행의 실제 `outputScale`을 기록합니다. **Windows 설정에서 직접 배율을 바꾸는 테스트와 구분**합니다.
- 이 배율 옵션은 [OpenJDK의 Hi-DPI 테스트 설명](https://cr.openjdk.org/~prr/javaone/2017/jdk9clientmigration.pdf)에 소개된 방식입니다.
- 작은 창에서는 사이드바와 중앙 콘텐츠를 스크롤합니다. 모든 패널을 억지로 축소하지 않습니다.
- 화면 캡처의 목록에는 격리 테스트 계정과 테스트 음악이 사용됩니다. 실제 사용자 데이터는 사용하지 않습니다.

테마별 전체 화면 모음:
[Midnight](stage7/screens-midnight.jpg) · [Lavender](stage7/screens-lavender.jpg) · [Sunset](stage7/screens-sunset.jpg) · [Ocean](stage7/screens-ocean.jpg) · [Aurora](stage7/screens-aurora.jpg) · [Pearl](stage7/screens-pearl.jpg)

## 기능 및 보안 검증 근거

| 항목 | 실제 검증 경로 |
|---|---|
| 개인·공유 재생, 이전/다음, 독립 제어, 기존 플레이어 정리 | DesktopSmokeTest, MySqlIntegrationTest |
| 랜덤·반복·자동 다음 곡·중복 재생 방지 | PlaybackQueueTest, RoomTest, MySqlIntegrationTest |
| 방 생성·입퇴장·방장 권한·방 분리 | ServerIntegrationTest, MySqlIntegrationTest, TogetherViewChecks |
| 재생·일시정지·탐색·중간 입장 동기화 | 실제 TCP 및 MySQL 통합 테스트 |
| 공유/개인 재생목록·드래그 순서·동시 수정 | MySqlIntegrationTest, DesktopSmokeTest |
| 채팅·긴 한글/영문/URL/이모지 | ChatPolicyTest, TogetherViewChecks |
| 좋아요 저장·사용자 분리·빠른 중복 요청 | FavoriteStorageTest, FavoriteViewChecks |
| 최근 음악·인기 차트·동점 정렬·재생 집계 | HomeDataIntegrationTest, ChartServiceTest, MySqlIntegrationTest |
| 설정 저장·복원·초기화·다른 사용자 분리 | AppearanceSettingsTest, SettingsViewChecks |
| 로그인·이메일 인증·등록·재설정 | EmailSecurityTest, MySqlIntegrationTest, AuthViewChecks |
| 인증번호 만료·오입력·재사용·세션 폐기 | EmailSecurityTest 및 실제 TCP 재설정 테스트 |
| 해시·TLS·인증서·사용자 권한 | TlsIntegrationTest, MySqlIntegrationTest |
| 재접속·캐시·파일 무결성·만료 토큰 | MySqlIntegrationTest, ProtocolSafetyTest |
| LP·색상·애니메이션 OFF·숨겨진 화면 정지 | LpViewChecks, AuthViewChecks, DesktopSmokeTest |

단위 테스트만으로 실제 재생을 통과했다고 판단하지 않습니다. GUI 테스트는 실제 MediaPlayer의 상태·재생 시간 진행, 두 클라이언트의 상태 및 기존 플레이어 폐기를 확인합니다. 사람이 스피커 소리를 듣고 평가한 테스트는 아닙니다.

## IntelliJ 실행 방법

1. 이 프로젝트 루트의 `pom.xml`을 IntelliJ에서 열고 Maven 프로젝트를 다시 불러옵니다.
2. Project SDK와 Maven Runner JRE를 **JDK 17**로 맞춥니다.
3. 기존 서버 DB 환경변수 또는 `db.properties`를 사용합니다. 설치·계정·V4 이메일 마이그레이션 설정은 [AUTH_STAGE6.md](AUTH_STAGE6.md)를 참고하세요. 이번 단계는 DB 마이그레이션을 추가하지 않습니다.
4. Maven `verify` 또는 `package` 후 기존 **SyncMusic Server Local** 실행 구성을 한 번 실행합니다.
5. **SyncMusic Client Local**을 실행합니다. 같은 PC에서 기본 접속은 `127.0.0.1:5555`입니다. CMD 서버와 IntelliJ 서버를 동시에 실행하지 않습니다.
6. Local 실행 구성은 명시적인 루프백 평문 테스트 모드입니다. 다른 PC나 외부 접속에는 기존 TLS 실행 구성과 신뢰 인증서를 사용합니다. TLS 검증을 끄지 않습니다.

## SMTP 설정

서버 실행 구성의 Environment variables에 다음 값을 설정합니다. 클라이언트나 Git에 비밀번호를 넣지 않습니다.

- `SYNCMUSIC_SMTP_HOST`, `SYNCMUSIC_SMTP_PORT`
- `SYNCMUSIC_SMTP_MODE`: `starttls` 또는 `ssl`
- `SYNCMUSIC_SMTP_USER`, `SYNCMUSIC_SMTP_PASSWORD`, `SYNCMUSIC_SMTP_FROM`
- `SYNCMUSIC_EMAIL_HMAC_KEY`: 최소 32바이트 난수의 Base64

예시는 루트 `smtp.env.example`, 상세 설명은 [AUTH_STAGE6.md](AUTH_STAGE6.md)에 있습니다. 이번 환경에 실제 SMTP 설정은 없었습니다. 메일 인증 상태·만료·재설정은 테스트 발송기를 주입해 검증하며 실제 외부 이메일 발송·수신은 별도 확인이 필요합니다.

## 검증하지 못한 범위

- 실제 SMTP 발송·수신과 제공자별 발송 제한.
- Windows 설정에서 100%·125%로 변경한 후 로그아웃/재로그인하거나 서로 다른 배율의 모니터 사이로 이동하는 테스트.
- 실제 물리 디스플레이 해상도를 1280×720 및 1920×1080으로 변경하는 테스트.
- 저사양 GPU의 FPS, 장시간(수시간 이상) 메모리 누수, 사람이 청취하는 오디오 품질 평가.
- Docker 실행은 이번 검증에서 사용하지 않습니다. 로컬의 격리된 실제 MySQL을 사용합니다.

## 최종 실행 결과

- **Maven verify BUILD SUCCESS** — 2026-11-29 18:37 KST, JDK 17.0.21.1, 소요 3분 25초.
- `-Dsyncmusic.mysql=true -Dsyncmusic.desktop=true -Dsyncmusic.load=true verify`: **100개 중 97개 통과, 실패 0, 오류 0, 제외 3**. 제외는 외부 Audius, 별도 JVM 화면 감사, Docker 테스트입니다.
- 별도 `ScreenAuditTest`: 네이티브 150%, JavaFX 강제 100%, 125% **각 1회 통과**. 네이티브 156개 화면 조합과 전체 화면 1개, 100%·125% 각각 14개를 캡처했습니다. 전체 화면 진입·복귀를 확인했으며 OS 물리 해상도 변경 검증은 아닙니다.
- **외부 AudiusDesktopTest는 1개 실패**. 검색 요청에서 `ConnectException`, 결과 대기 시간 초과가 발생했습니다. 독립 HTTPS 요청도 `Could not resolve host: api.audius.co`로 실패했습니다. 이 실행 환경의 DNS 접근 실패로 검색·스트리밍·공유 재생을 실제 확인하지 못했습니다. 서비스 전체 장애라고 단정하지 않으며, 네트워크가 가능한 환경에서 재검증이 필요합니다. API 파싱/검증 단위 테스트 4개는 통과했습니다.
- 실제 SMTP 환경변수가 없어 외부 발송·수신은 미검증입니다. 인증 로직/재설정/세션 폐기 테스트 통과와 실제 이메일 발송 성공을 구분합니다.

빌드·검증 로그: [전체](stage7/full.txt), [6개 테마](stage7/screens.txt), [100%](stage7/scale100.txt), [125%](stage7/scale125.txt), [Audius 실패](stage7/audius.txt), [독립 네트워크 확인](stage7/audius-network.txt).

### 부하 테스트

실제 TCP·격리 MySQL, 같은 PC의 루프백 평문 테스트입니다. 인터넷 지연이나 TLS 부하 수치를 의미하지 않습니다. TLS의 인증서 및 보안 기능은 별도 통합 테스트로 확인했습니다.

| 동시 접속 | 방 수 | 채팅 응답/요청 | 오류 | 채팅 왕복 p95 |
|---:|---:|---:|---:|---:|
| 10 | 1 | 30/30 | 0 | 12.51ms |
| 50 | 5 | 150/150 | 0 | 20.52ms |
| 100 | 10 | 300/300 | 0 | 16.22ms |

[실제 측정 JSON](stage7/load.json). 테스트 프로세스의 최고 힙 관측치는 약 457MiB입니다. 짧은 부하 실행 결과이며 장시간 메모리 누수 부재를 입증하지 않습니다.

### 실제 실행 스크린샷

[로그인](stage7/login.png) · [홈](stage7/home.png) · [함께 듣기](stage7/together.png) · [Audius 연결 실패 화면](stage7/audius-unavailable.png).

[전체 원본 캡처 및 실행별 배율 기록 ZIP](stage7/screen-audit.zip)에는 이번 성공 실행의 결과 목록에 포함된 PNG만 보관했습니다. 1280×720에서는 함께 듣기 중앙 콘텐츠를 내려서 채팅 입력창을 사용하며, 하단 개인 재생바는 계속 보입니다.

남은 검증은 실제 SMTP, DNS 접근 가능한 환경의 Audius, 실제 Windows 배율 변경·다중 모니터, 장시간 실행과 청취 평가입니다. 위 항목까지 모두 검증 완료한 상태로 보고하지 않습니다.

