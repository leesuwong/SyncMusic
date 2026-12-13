# SyncMusic Midnight 2.0

기존 Java Socket·JavaFX 음악 앱을 확장한 프로젝트입니다. 공통 UI는 Midnight Glass를 기본으로 하는 6개 테마와 LP 컴포넌트를 사용하며 Pretendard 글꼴과 벡터 아이콘을 유지합니다. 제어·채팅은 TCP JSON, 로컬 음악은 MySQL LONGBLOB과 별도 파일 소켓, 온라인 음악은 Audius HTTPS를 사용합니다.

최근 UI 작업: [1단계 공통 디자인·LP 구현 및 검증](docs/GLASS_STAGE1.md). **설정 → 테마**에서 색상과 애니메이션을 변경할 수 있습니다.

## 먼저 실행하기

IntelliJ에서 **이 폴더의 pom.xml**을 열고 Maven 프로젝트로 불러오세요. Project SDK와 Maven Runner JRE는 **JDK 17**을 선택합니다. JavaFX는 Maven이 내려받습니다. 이전 단일 모듈의 target/syncmusic-1.0.0.jar는 사용하지 않습니다.

1. 서버 PC에 MySQL을 준비하고 schema.sql로 빈 syncmusic DB를 만듭니다. 기존 DB가 있으면 삭제하지 말고 [이전 절차](DATABASE.md)를 따라 백업합니다.
2. db.properties.example을 db.properties로 복사해 본인의 접속 정보를 넣습니다. 파일은 Git과 배포 ZIP에서 제외됩니다.
3. Maven 창의 루트 Lifecycle → verify로 빌드합니다. 터미널에서는 `build.cmd`도 가능합니다.
4. DB 테이블 설치·업그레이드는 DDL 권한 계정으로 `migrate-db.cmd`를 한 번 실행합니다. 기존 8개 테이블이 있는 버전은 `migrate-db.cmd --baseline-existing`를 사용합니다. 실행 후 일반 서버 계정으로 되돌립니다.
5. 같은 PC 개발 테스트는 IntelliJ 실행 구성에서 **SyncMusic Server Local**, **SyncMusic Client Local**을 각각 실행합니다. 또는 server-local.cmd와 client-local.cmd를 실행합니다. Local 구성은 다른 PC 접속용이 아닙니다.
6. 외부·같은 Wi-Fi의 다른 PC는 반드시 TLS를 설정합니다. [실행·배포 안내](DEPLOYMENT.md)를 보세요.

**서버는 하나만 실행합니다.** IntelliJ에서 SyncMusic Server를 실행했다면 서버 CMD를 동시에 켜지 않습니다. 각 사용자는 별도 SyncMusic Client를 실행합니다. MySQL 서비스는 서버 PC에서 실행돼 있어야 합니다.

## 화면과 조작

- 홈: 최근 개인 재생 6곡, 오늘 인기 5곡, 활성 방. 곡을 누르면 개인 재생, 방 카드는 입장입니다.
- 함께 듣기: 방별 목록·방 선택·채팅과 공유 재생 제어. 순서는 드래그로 바꿉니다. 방장 기본 권한은 HOST이며 ALL로 바꾸면 참여자도 재생·삭제·순서를 제어합니다.
- 마이페이지/좋아하는 곡: 개인 목록, 이름 변경·삭제, 저장 및 공유. 여기서 음악을 재생하면 자동으로 개인 재생으로 전환됩니다.
- 하단·확장 플레이어: **개인 재생 전용 제어**입니다. 공유 음악은 함께 듣기 화면에서 제어합니다. 음량은 각 사용자에게만 적용됩니다. 개인 재생 중에도 방과 채팅은 유지되고, 함께 듣기 복귀를 누르면 방의 현재 위치로 돌아옵니다.
- 음악 검색: 로그인한 서버를 통해 Audius를 검색합니다. 더블클릭은 개인 재생, 저장·공유 아이콘은 각각 내 목록과 현재 방에 추가합니다. 온라인 곡의 원본 오디오는 DB에 저장하지 않습니다.
- 차트: 일간·주간·전체 TOP 10, 서울 시간 경계. 공유 재생은 청취 인원과 관계없이 세션당 1회입니다. 일시정지·재개·탐색·중간 입장은 중복 집계하지 않습니다.
- 셔플·반복은 개인과 방이 독립적입니다. 한 곡 반복에서도 수동 다음 곡은 다음 곡으로 이동합니다.

![함께 듣기](docs/together.png)

채팅은 최대 1,000 Unicode 코드 포인트, 화면에 최근 500개 메시지를 **메시지 단위**로 보관합니다. Shift+Enter는 줄바꿈, Enter는 전송이며 서버 확인 전 입력을 지우지 않습니다.

## 빌드와 검증

```powershell
.\mvnw.cmd -B -ntp clean verify
# 격리한 테스트 DB(syncmusic_test) 환경변수를 설정한 경우만:
.\mvnw.cmd -Dsyncmusic.mysql=true -Dsyncmusic.desktop=true -Dsyncmusic.load=true verify
# 외부 Audius와 실제 JavaFX 재생은 별도 JVM 실행:
.\mvnw.cmd -Dsyncmusic.audius=true -Dtest=AudiusDesktopTest test
```

테스트 DB 환경변수: SYNCMUSIC_TEST_DB_URL, SYNCMUSIC_TEST_DB_USER, SYNCMUSIC_TEST_DB_PASSWORD. 테스트는 DB 이름이 정확히 syncmusic_test인 URL만 허용합니다. 운영 DB를 테스트 URL로 지정하지 마세요. Docker가 있으면 `-Dsyncmusic.containers=true`로 Testcontainers 테스트를 켭니다.

실제 결과와 실행하지 못한 항목은 [VERIFICATION.md](VERIFICATION.md), 측정 수치는 [PERFORMANCE.md](PERFORMANCE.md), 세부 진행 상태는 [IMPLEMENTATION_STATUS.md](docs/IMPLEMENTATION_STATUS.md)에 기록합니다. **전체 지시서의 모든 항목을 완료했다고 의미하지 않습니다.**

## 주요 파일

| 모듈 | 역할 |
|---|---|
| syncmusic-common | Envelope v6, 메시지·모델, TLS Transport, 재생 순서 전략 |
| syncmusic-server | 인증, 방별 명령 처리, Repository/JDBC, 파일 전송, 캐시·지표 |
| syncmusic-client | JavaFX 화면, 플레이어, 재접속, 파일 캐시·Audius 스트리밍 |
| syncmusic-integration-tests | 단위·TCP·MySQL·TLS·GUI·부하 테스트 |

[설계](ARCHITECTURE.md) · [프로토콜](PROTOCOL.md) · [DB](DATABASE.md) · [보안](SECURITY.md) · [배포](DEPLOYMENT.md) · [문제 해결](TROUBLESHOOTING.md) · [변경 기록](CHANGELOG.md)


6단계 로그인·이메일 인증·비밀번호 재설정 구현 및 SMTP 설정: [AUTH_STAGE6.md](docs/AUTH_STAGE6.md).

LP 및 최신 로그인 시안 반영, 실행 화면과 검증: [LP_FINAL.md](docs/LP_FINAL.md).

## 7단계 최종 검증

[실제 빌드·기능·보안 테스트 결과, 실행 방법, SMTP 설정 및 남은 검증](docs/STABILIZATION_STAGE7.md)을 참고하세요.
