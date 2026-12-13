# SyncMusic 3단계 — 함께 듣기 및 재생목록

2026-11-28. [사용자 함께 듣기 시안](together-v3/design-reference.png)과 기존 Midnight Glass 디자인을 기준으로 구현했습니다. [taste-skill](https://github.com/Leonxlnx/taste-skill/blob/main/skills/taste-skill/SKILL.md)의 정렬·여백·절제된 효과 원칙을 적용하고 기존 JavaFX·6개 테마·LP·애니메이션·앨범 이미지 캐시를 재사용했습니다.

## 구현

- 방 밖에서는 방 이름·방장·인원·현재 곡을 표시하고 기존 생성·입장·새로고침 기능을 제공합니다. 방 안에서는 상단에 방 이름·방장·제어 권한·설정·초대 정보 복사·나가기를 표시합니다.
- 방 내부는 왼쪽 공유 플레이어/공유 목록, 오른쪽 참여자/채팅의 네 영역입니다. 참여자 닉네임·방장 왕관·접속 표시를 제공합니다.
- 공유 플레이어에 큰 정사각형 커버와 뒤로 보이는 LP, 제목·가수·좋아요·시간·진행바·랜덤/이전/재생/다음/반복을 연결했습니다. 공유 상태에 따라 LP가 회전·정지하며, 개인 재생을 듣는 동안에도 공유 상태를 표시합니다.
- 공유/개인 목록과 목록 팝업에 같은 리스트 디자인을 적용했습니다. 52px 커버, 76px 행, 제목 아래 가수, 시간, 좋아요, 더보기, 현재 곡 강조를 제공합니다. 공유 목록은 전체 곡 수와 DB의 실제 추가자를 표시합니다. 행 높이를 줄이지 않고 내부 스크롤을 사용합니다.
- 삭제·공유 곡 재생·드래그 순서 변경은 기존 서버 권한을 유지하고 클라이언트에서도 권한을 확인합니다. 랜덤·반복·방 설정은 기존 방장 전용 정책입니다.
- 채팅은 기존 Enter 전송/Shift+Enter 줄바꿈·전송 확인·길이 제한·중복 방지 규칙을 유지합니다. 메시지는 가변 높이로 줄바꿈하고, 자기 메시지는 정렬과 배경으로 구분하며, 작성자·시간·왕관을 표시합니다. 채팅 목록만 스크롤되고 입력창은 패널 아래에 고정됩니다.

## 개인/공유 재생 분리

하단 바와 확장 플레이어는 개인 곡·목록·위치·랜덤/반복 상태만 표시하고 조작합니다. 공유 음악을 듣는 중에도 개인 곡과 위치는 유지되며 하단 재생으로 이전 위치에서 개인 재생을 재개합니다. 하단 목록 팝업의 기본 탭도 개인 목록이며, 공유 목록 탭의 재생 메뉴는 해당 곡을 **개인 재생**합니다.

상단 공유 플레이어만 음악방 재생을 제어합니다. 공유 재생으로 복귀할 때 개인 위치를 보관하고, 개인 재생을 다시 열 때 기존 재생 세션을 재사용하여 재개 횟수를 추가 집계하지 않습니다. 실제 오디오용 MediaPlayer는 기존처럼 하나만 사용하며 출력 전환 때 이전 플레이어를 dispose합니다. 두 소리를 동시에 출력하는 방식으로 바꾸지 않았습니다.

## 데이터 및 변경 파일

DB의 기존 `room_playlist_items.added_by`와 `users.nickname`을 조회합니다. 스키마나 의존성을 추가하지 않았습니다. 기존 `PLAYLIST` 메시지의 선택적 `users` 배열에 항목 순서와 일치하는 추가자 닉네임을 전달합니다. JSON 필드·프레임·프로토콜 버전 6·메시지 타입은 유지하며, 이 메타데이터가 없는 서버 응답에는 `정보 없음`을 표시합니다. 인증·TLS·채팅 메시지는 변경하지 않았습니다.

| 파일 | 역할 |
|---|---|
| `syncmusic-client/src/main/java/syncmusic/SyncMusicApp.java` | 방 안/밖 배치, 참여자, 목록 셀/메뉴/권한, 개인 위치 복원, 기존 플레이어 출력 전환 |
| `syncmusic-client/src/main/java/syncmusic/controller/RoomControlsController.java` | 공유 플레이어의 LP·커버·곡·권한·시간 |
| `syncmusic-client/src/main/resources/syncmusic/view/room-controls.fxml` | 공유 플레이어 배치 |
| `syncmusic-client/src/main/java/syncmusic/controller/ChatController.java` | 가변 높이 말풍선·작성자/시간 폭·자기 메시지 정렬 |
| `syncmusic-client/src/main/resources/syncmusic/midnight.css` | 기존 테마 토큰 기반 함께 듣기/목록/채팅 스타일 |
| `syncmusic-common/src/main/java/syncmusic/Message.java` | 기존 PLAYLIST 필드의 추가자 메타데이터 팩토리 |
| `syncmusic-server/src/main/java/syncmusic/repository/RoomRepository.java` | 추가자 조회 계약, 메모리 저장소 기본 fallback |
| `syncmusic-server/src/main/java/syncmusic/infrastructure/database/JdbcRoomRepository.java` | PreparedStatement 기반 추가자 조회와 자원 해제 |
| `syncmusic-server/src/main/java/syncmusic/MusicServer.java` | 변경/입장/재조회 시 추가자 전달, 조회 오류 fallback |
| `syncmusic-integration-tests/src/test/java/syncmusic/TogetherViewChecks.java` | 실제 두 창의 3단계 UI·권한·독립 재생·채팅·스크린샷 검사 |
| `syncmusic-integration-tests/src/test/java/syncmusic/DesktopSmokeTest.java` | 기존 GUI 회귀에 3단계 검사 연결 |
| `syncmusic-integration-tests/src/test/java/syncmusic/MySqlIntegrationTest.java` | 실제 추가자, 서버 재시작·나중 입장 복원 검사 |
| `syncmusic-integration-tests/src/test/java/syncmusic/ProtocolSafetyTest.java` | 기존 버전/필드 형태와 추가자 round-trip 검사 |

기존 IntelliJ 서버/클라이언트 실행 구성을 그대로 사용합니다. 이번 버전의 서버와 클라이언트를 다시 빌드해 실행하면 추가자 정보까지 표시됩니다.

## 검증 결과

**BUILD SUCCESS — 관련 검사 49개 성공, 실패 0, 오류 0, 건너뜀 0.** 최종 빌드 1분 14초. [테스트 기록](together-v3/test-result.txt). JDK 17.0.21.1 / JavaFX 17.0.12 / Windows / 운영 환경과 분리된 MySQL `127.0.0.1:33317/syncmusic_test`를 사용했습니다. 전체 테스트를 재실행했다는 의미는 아닙니다.

| 검사 | 통과 수 |
|---|---:|
| AppearanceSettings / ChatPolicy | 2 / 2 |
| DesktopSmoke (실제 두 창) / HomeDataIntegration | 1 / 1 |
| MySqlIntegration 선택 검사 | 8 |
| PlaybackClock / PlaybackQueue / PlaybackState | 3 / 2 / 2 |
| ProtocolSafety / ReconnectPolicy | 5 / 1 |
| Room / ServerIntegration | 5 / 17 |

JDK 17과 별도 테스트 DB 환경변수를 설정한 상태에서 재현합니다.

```powershell
$checks='DesktopSmokeTest,AppearanceSettingsTest,HomeDataIntegrationTest,ServerIntegrationTest,RoomTest,PlaybackQueueTest,PlaybackStateTest,PlaybackClockTest,ChatPolicyTest,ProtocolSafetyTest,ReconnectPolicyTest'
$mysqlChecks='roomListsAreIsolatedAndHostPermissionsUseAuthenticatedIds+playlistContributorsSurviveRestartAndLateJoin+automaticReconnectRestoresRoomAndRotatesCredentialAcrossServerRestart+sharedPreparationPauseSeekLateJoinAndDuplicatesCountOnce+personalSessionsDoNotChangeRoomAndBothModesContributeToRanking+autoNextWaitsForFilesAndDuplicateNextDoesNotSkipTwoSongs+dragReorderRollsBackOnSqlFailureAndChatSurvivesDbError+favoriteCommandIsPrivateAndIdempotent'
.\mvnw.cmd -Dsyncmusic.mysql=true -Dsyncmusic.desktop=true "-Dtest=$checks,MySqlIntegrationTest#$mysqlChecks" verify
```

- 실제 두 클라이언트의 공유 재생·일시정지·위치 동기화, 음악 추가/삭제/재정렬, 채팅 회귀를 검증했습니다.
- 개인 이전/다음/정지/위치/랜덤/반복과 공유 상태 분리, 복귀 후 개인 위치 복원·중복 집계 방지·이전 플레이어 dispose를 검증했습니다.
- 방장 전용 제어, 모두 제어 권한의 즉시 반영/회수, 추가자 유지와 재시작, 자동 재연결, 프로토콜·채팅 정책을 검증했습니다.
- 6개 테마, 1440×1000 및 1140×800 창, 내부 스크롤, 긴 한글/영어/URL/이모지/여러 줄 메시지의 실제 렌더링 높이를 검증했습니다.
- `-Dsyncmusic.togetherManualDrag=true -Dtest=DesktopSmokeTest` 실행 중 computer-use 도구로 실제 첫 번째 곡을 두 번째 곡 위로 드래그했습니다. 테스트가 양쪽 클라이언트의 변경된 순서를 확인하고 나머지 GUI 검사를 통과했습니다. [실제 드래그 실행 기록](together-v3/drag-test-result.txt)

## 실행 화면

실제 JavaFX 창과 별도 테스트 DB의 음악/채팅 화면입니다. 시안의 상용 곡이나 사용자 아바타를 임의로 등록하지 않았습니다. 커버가 없는 WAV에는 기존 벡터 커버를 사용하며 파란 그라데이션 커버는 앨범 이미지 비율 검사용 데이터입니다.

![함께 듣기](together-v3/together-v3-midnight.png)

[작은 창](together-v3/together-v3-compact.png) · [개인 목록](together-v3/together-v3-personal-list.png) · [긴 채팅](together-v3/together-v3-chat-long.png) · [방 목록](together-v3/together-v3-lobby.png)

[Lavender](together-v3/together-v3-lavender.png) · [Sunset](together-v3/together-v3-sunset.png) · [Ocean](together-v3/together-v3-ocean.png) · [Aurora](together-v3/together-v3-aurora.png) · [Pearl](together-v3/together-v3-pearl.png)

## 남은 확인 및 제한

- 현재 코드에는 초대 URL을 처리하는 기능이 없어, 서버 주소·포트·방 이름·ID를 **복사**하는 방식으로 제공합니다. 링크를 누르면 앱이 열리거나 다른 네트워크에서 자동 접속되는 기능은 추가하지 않았습니다. localhost를 복사한 경우 상대에게 실제 접속 가능한 서버 주소를 알려야 합니다.
- 외부 Audius 실서비스 재생/앨범 응답과 다른 PC·모든 DPI 환경은 이번 검사에 포함하지 않았습니다. 기존 연동과 기본 커버 fallback을 유지합니다.
- UI 캡처·동기화 검사는 로컬 두 클라이언트와 테스트 DB 기준이며 외부 인터넷 연결 시험 결과는 아닙니다.
