# SyncMusic 5단계 — 설정 화면

2026-11-28. 기존 JavaFX / TCP / MySQL / Audius / TLS 구조를 유지했다.

## 구현 내용

- 왼쪽 6개 카테고리, 오른쪽 선택한 상세 설정 한 개만 표시. 상세 영역 독립 스크롤, 6개 테마 미리보기 및 선택 표시. 창이 좁으면 테마 카드가 다음 행으로 흐른다.
- 화면: 즉시 테마 적용, 작게/보통/크게, 애니메이션, 커버 색 기반 배경, 디자인 초기화. 커버 배경 기본 OFF. 8×8 표본의 평균색을 채도 0.12~0.38, 테마별 밝기로 제한하고 전경과 글자에는 블러를 적용하지 않는다. OFF 시 선택 테마로 복귀한다. 애니메이션 OFF는 기존 LP/전환 공통 정책을 사용한다.
- 음악: 기본 음량, 마지막 음량/곡/개인 위치 기억, 자동 다음 곡, 기본 반복·랜덤. 저장한 곡은 로그인 후 **정지 상태**로 표시하고 직접 재생 버튼을 눌러야 세션·재생 기록이 생성된다. 개인 옵션이 음악방 정책을 바꾸지 않는다. 기존 취침 타이머 유지.
- 함께 듣기·알림: 입퇴장, 채팅, 초대, 알림음, 방해 금지. 중복 항목은 같은 값으로 즉시 동기화. 채팅 알림을 꺼도 메시지는 채팅에 남는다. 오류·보안 경고는 방해 금지에서도 표시한다. 알림음은 OS 알림음을 사용한다.
- 기존 초대 정보 복사는 유지하고, 접속한 계정 아이디로 보내는 초대 동작을 연결했다. 수신자는 초대 알림을 허용한 경우 확인 후 입장한다. 초대 수신만으로 방 이동하지 않는다.
- 계정: 현재 프로필, 닉네임 변경, 현재 비밀번호 확인을 거치는 비밀번호 변경, 로그아웃. 기존 PBKDF2 해시와 TCP 인증 세션 재사용. 비밀번호 변경 시 기존 재접속 토큰을 폐기하고 현재 클라이언트의 토큰을 갱신하여 재생·연결을 유지한다. 변경 요청과 초대에 요청 횟수 제한 적용.
- 프로그램 정보: Maven의 실제 project.version을 빌드 리소스로 표시. 전체 설정 초기화는 계정·음악 파일·좋아요·재생목록을 삭제하지 않는다.
- 서버 주소·포트·회원가입·로그인은 상단 연결 버튼의 별도 화면에서 처리. 고급 네트워크/캐시/개발 정보는 일반 설정에서 제외했다. 자동 재연결·캐시·TLS는 내부 유지.

## 저장과 데이터

기존 AppearanceSettings의 Properties 및 원자적 파일 교체를 확장했다. 서버 주소·포트·인증 사용자 ID를 해시한 `profiles/<hash>.properties`에 계정별로 저장한다. 비밀번호나 인증 토큰은 설정 파일에 저장하지 않는다. 기존 개인 음악 라이브러리 파일과 서버 DB 목록은 초기화 대상이 아니다.

DB 마이그레이션이나 새 테이블은 없다. 닉네임/비밀번호는 기존 users를, 재접속 토큰은 기존 auth_sessions를 사용한다. 클라이언트가 보낸 임의 사용자 ID를 사용하지 않고 서버의 인증 세션 사용자만 변경한다. 실제 운영 DB 설정 및 데이터는 변경하지 않았다.

## 주요 변경 파일

| 파일 | 변경 |
| --- | --- |
| syncmusic-client/.../controller/PreferencesController.java | 6개 설정 카테고리, 미리보기·옵션·계정 폼 |
| syncmusic-client/.../ui/AppearanceSettings.java | 개인 설정 저장·복원·초기화·알림 정책 |
| syncmusic-client/.../ui/ThemeManager.java | 글자 크기 적용 |
| syncmusic-client/.../ui/GlassBackground.java | 커버 기반 색상 보정 |
| syncmusic-client/.../SyncMusicApp.java | 설정과 실제 재생·알림·로그인 연결, 접속 화면 분리 |
| syncmusic-client/.../MusicClient.java | 계정 변경 후 재접속 토큰 갱신 |
| syncmusic-client/src/main/resources/syncmusic/midnight.css | 설정 레이아웃, 크기별 글자 스타일 |
| syncmusic-client/pom.xml, src/main/resources-filtered/syncmusic/build-info.properties | 실제 버전 리소스 생성 |
| syncmusic-server/.../db/UserDAO.java | 인증 사용자 프로필·비밀번호 변경 |
| syncmusic-server/.../db/MusicStore.java, JdbcMusicStore.java | 기존 DB 연결 재사용 |
| syncmusic-server/.../MusicServer.java | 계정 변경·초대 명령, 기존 토큰 폐기, 참여자 표시 갱신 |
| syncmusic-integration-tests/.../AppearanceSettingsTest.java | 저장·복원·사용자 분리·초기화 |
| syncmusic-integration-tests/.../MySqlIntegrationTest.java | 실제 DB/TCP 계정 변경·초대·기존 토큰 거부 |
| syncmusic-integration-tests/.../SettingsViewChecks.java, DesktopSmokeTest.java | 실제 JavaFX 실행·설정·재시작 검증 |

Java 경로의 ...는 src/main/java/syncmusic이며 테스트는 src/test/java/syncmusic이다.

## 검증

JDK 17, 격리된 MySQL `127.0.0.1:33317/syncmusic_test`, 실제 TCP 서버와 JavaFX 두 클라이언트를 사용했다.

`mvnw.cmd -Dsyncmusic.mysql=true -Dsyncmusic.desktop=true verify`

BUILD SUCCESS: 총 94개 중 **91개 통과**, 실패 0, 오류 0, 선택 실행 3개 제외(AudiusDesktopTest, ContainerMySqlTest, LoadTest).

- 설정 파일 저장·복원·디자인/전체 초기화, 다른 사용자 분리, 기존 라이브러리 보존.
- 여섯 테마 즉시 적용 중 같은 MediaPlayer·클라이언트·방 유지 및 음악 계속 재생.
- 카테고리 하나만 표시, 입퇴장/초대 옵션 동기화, 애니메이션 OFF.
- 실제 앱 종료 및 새 앱 인스턴스로 같은 계정 재로그인: 마지막 곡/위치/음량 복원, 자동 재생 없음, 재생 기록 증가 없음.
- 실제 DB: 닉네임 변경, 잘못된 현재 비밀번호 거부, 변경 후 구 비밀번호 및 구 재접속 토큰 거부, 새 비밀번호 로그인, 연결 유지.
- 실제 TCP: 접속 사용자에게 방 초대 전달. 기존 음악방·권한·재생 동기화·좋아요·TLS 회귀 검증 포함.

최종 화면 보완 후 DesktopSmokeTest를 별도 재실행하여 글자 실제 크기 증가, 커버 색상 상한, 방해 금지 중 필수 오류 표시도 검증했다. DesktopSmokeTest 1개 통과, BUILD SUCCESS. 결과와 스크린샷은 `docs/settings-v5`에 보관했다.

## 실행

IntelliJ에서 프로젝트 루트 pom.xml을 Maven으로 다시 불러오고 JDK 17로 빌드한 뒤 기존 서버와 클라이언트 실행 구성을 사용한다. 서버도 이번 코드로 재실행해야 계정 변경·초대를 사용할 수 있다. 사이드바 **설정**에서 카테고리를 선택한다. 로그인 및 서버 주소는 상단 **연결 설정** 버튼을 사용한다.

## 남은 검증 범위

실시간 Audius 서비스, Docker 및 부하 테스트는 이번 단계에서 별도 실행하지 않았다. OS 알림음 호출은 연결했지만 실제 스피커 출력은 청취 검증하지 않았다. 전체 회귀 실행 중 기존 서버 종료 경합 테스트에서 SerialExecutor 종료 경고가 한 번 기록되었으며 테스트 실패는 없었다. C:/Tcpip 사본과 이전 배포 ZIP은 갱신하지 않았다.

디자인 참고: [taste-skill](https://github.com/Leonxlnx/taste-skill/blob/main/skills/taste-skill/SKILL.md)의 일관된 여백과 절제된 상호작용 원칙을 JavaFX에 응용했다. 사용자 시안과 기존 공통 디자인을 우선했다.
