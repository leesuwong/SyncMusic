# SyncMusic 2단계 — 홈 화면 리디자인

2026-11-27. [사용자 시안](glass/design-reference.png)을 기준으로 1단계 디자인 시스템과 6개 테마를 재사용했습니다. [taste-skill](https://github.com/Leonxlnx/taste-skill/blob/main/skills/taste-skill/SKILL.md)의 정렬·여백·절제된 효과 원칙을 JavaFX에 적용했습니다.

## 구현

- 왼쪽 문구와 함께 듣기 이동 버튼, 오른쪽 LP로 배너를 구성했습니다. 홈의 활성 음악방 목록과 개별 입장 버튼을 제거했습니다. 함께 듣기 버튼은 기존 방 화면으로 이동하며 현재 참여 중인 방을 바꾸지 않습니다.
- 홈 LP는 **개인 음악의 실제 재생·일시정지 상태**를 따릅니다. 현재 곡의 앨범 이미지를 중앙에 표시하고, 이미지나 개인 재생곡이 없으면 SyncMusic 기본 라벨을 표시합니다. 기존 10초 회전, 애니메이션 설정, 숨긴 화면의 정지 처리를 재사용합니다.
- 인증된 사용자에게 서버가 제공하는 최근 음악 6개를 표시합니다. 정사각형 커버·제목·가수, 클릭 개인 재생, 전체 보기 이동을 연결했습니다. 넓은 창에는 6개, 작은 창에는 가로 스크롤을 제공합니다.
- 인기 차트는 기존 `RANKINGS` 서버 API의 일간·주간·전체 TOP 10입니다. 순위·커버·제목·가수·횟수·재생 버튼을 표시합니다. 넓은 화면에서는 두 열, 작은 화면에서는 한 열입니다. 이전 탭의 늦은 응답은 현재 탭을 덮지 않습니다.
- 최근 음악과 차트 항목의 우클릭 메뉴를 기존 좋아하는 곡 저장 기능에 연결했습니다. 데이터 없음·차트 로딩 실패 안내를 제공합니다.
- 중앙 콘텐츠만 세로 스크롤되며 사이드바와 하단 개인 재생바는 유지됩니다. 테마·페이지 전환 시 기존 플레이어·로그인·서버 연결을 유지합니다.

음악 제목·가수·횟수는 실제 서버 데이터이며 시안의 예시 음악을 하드코딩하지 않았습니다. 앨범 이미지는 이미 내려받은 로컬 파일의 메타데이터 또는 [Audius API의 artwork](https://docs.audius.co/api/)에서 가져옵니다. 홈 표시를 위해 음악 파일을 새로 내려받거나 추가 MediaPlayer를 만들지 않습니다. 이미지가 없거나 조회에 실패하면 기존 벡터 커버를 표시합니다. 외부 이미지는 HTTPS·크기·시간 제한과 최대 64개 캐시를 사용하고, 이미지 수신은 백그라운드에서, UI 갱신은 JavaFX 스레드에서 처리합니다.

## 변경 파일

| 파일 | 변경 내용 |
|---|---|
| `syncmusic-client/src/main/java/syncmusic/controller/HomeController.java` | 배너, 실제 최근 음악, 기간별 차트, 개인 재생 LP 연결 |
| `syncmusic-client/src/main/java/syncmusic/controller/HomeArtwork.java` | 홈 앨범 이미지 비동기 조회·캐시·비율 유지·기본 라벨 |
| `syncmusic-client/src/main/java/syncmusic/controller/HomeAlbumCover.java` | 정사각형 커버와 기존 기본 커버 재사용 |
| `syncmusic-client/src/main/java/syncmusic/SyncMusicApp.java` | 기존 HOME/RANKINGS 응답, 개인 재생 상태, 화면 이동 콜백 연결 |
| `syncmusic-client/src/main/resources/syncmusic/view/home.fxml` | 시안 기반 홈 배치와 스크롤 |
| `syncmusic-client/src/main/resources/syncmusic/midnight.css` | 홈 전용 스타일, 기존 테마 토큰 사용 |
| `syncmusic-integration-tests/src/test/java/syncmusic/HomeDataIntegrationTest.java` | 사용자별 최근 6곡과 실제 DB/TCP 기간 차트 검증 |
| `syncmusic-integration-tests/src/test/java/syncmusic/DesktopSmokeTest.java` | 홈 조작·LP·이미지·테마·작은 창 회귀 및 실제 캡처 |

새 의존성·DB 스키마·프로토콜·서버 기능 변경은 없습니다. 기존 IntelliJ 서버/클라이언트 실행 구성을 사용하며 클라이언트 재실행 후 홈에서 확인할 수 있습니다.

## 빌드 및 테스트

**BUILD SUCCESS — 6개 성공, 실패 0, 오류 0, 건너뜀 0.** [실제 실행 기록](home-v2/test-result.txt)

JDK 17.0.21.1, JavaFX 17.0.12, Windows, 운영 DB와 분리된 MySQL `127.0.0.1:33317/syncmusic_test`에서 검사했습니다. 테스트 DB 환경변수를 설정한 뒤 실행합니다.

```powershell
.\mvnw.cmd -Dsyncmusic.mysql=true -Dsyncmusic.desktop=true -Dtest=AppearanceSettingsTest,ChartServiceTest,HomeDataIntegrationTest,DesktopSmokeTest verify
```

| 검사 | 결과 |
|---|---|
| AppearanceSettingsTest 2개 | 6개 테마 대비·설정 저장/복구 통과 |
| ChartServiceTest 2개 | 기존 기간별 차트 집계 검사 통과 |
| HomeDataIntegrationTest 1개 | 실제 MySQL·TCP 로그인, 사용자별 최근 6곡 분리, 일간/주간/전체 응답·횟수 통과 |
| DesktopSmokeTest 1개 | 실제 두 JavaFX 창의 기존 공유/개인 재생·채팅·드래그 회귀, 홈 최근 음악과 기간 탭, 오래된 응답 무시, 전체 보기, 개인 재생 LP 회전/일시정지/숨김/모션 OFF, 기본 라벨, 비정사각형 이미지 크롭·큰 이미지 축소, 6개 테마, 1140×800 가로 스크롤·차트 한 열 배치 통과 |

전체 프로젝트의 모든 테스트를 다시 실행한 결과는 아니며 이번 단계 관련 검사 결과입니다.

## 실제 홈 화면

테스트 DB의 음악과 재생 기록을 표시한 실제 JavaFX 실행 화면입니다. 첫 번째 곡의 그라데이션 이미지는 비정사각형 앨범 이미지 처리 검증용 입력입니다. 외부 Audius 앨범을 실제로 조회한 화면으로 주장하지 않습니다.

![Midnight 홈](home-v2/home-v2-midnight.png)

[차트 영역](home-v2/home-v2-chart.png) · [기본 LP 라벨](home-v2/home-v2-default-label.png) · [작은 창](home-v2/home-v2-compact.png) · [가로 스크롤](home-v2/home-v2-scroll.png)

[Lavender](home-v2/home-v2-lavender.png) · [Sunset](home-v2/home-v2-sunset.png) · [Ocean](home-v2/home-v2-ocean.png) · [Aurora](home-v2/home-v2-aurora.png) · [Pearl](home-v2/home-v2-pearl.png)

## 남은 확인 및 기존 제한

- 외부 Audius 앨범 이미지의 실제 서비스 응답과 다른 PC/DPI 환경은 이번 검사에서 확인하지 않았습니다. 이미지 실패 시 기본 커버를 유지하도록 구현했습니다.
- 전체 보기는 기존 최근 음악 전용 화면으로 연결됩니다. 현재 서버의 최근 음악 조회는 6곡이므로 과거 전체 이력 탐색이나 페이지네이션은 제공하지 않습니다. 서버 범위를 확대하는 작업은 이번 홈 단계에 추가하지 않았습니다.
- 2단계 홈 리디자인까지만 구현했습니다.
