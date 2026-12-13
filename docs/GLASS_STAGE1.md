# SyncMusic 1단계 — 공통 디자인과 LP

2026-11-27. 사용자가 제공한 [홈 시안](glass/design-reference.png)을 우선 적용했습니다. [design-taste-frontend](https://github.com/Leonxlnx/taste-skill/blob/main/skills/taste-skill/SKILL.md)의 공통 토큰, 정렬·여백, 절제된 효과, 실제 화면 검수 지침을 JavaFX에 맞게 응용했습니다. 웹 사이트용 HTML·WebGL·브라우저 검사 도구는 JavaFX 앱에 추가하지 않았습니다.

## 구현

- Midnight/Lavender/Sunset/Ocean/Aurora/Pearl Glass 6개 테마. 기본은 Midnight이며 요청한 네 가지 색을 각 배경에 사용합니다. 글자·아이콘·버튼·패널·대화상자가 함께 바뀝니다.
- 네이비·청록·보라 배경, 반투명 사이드바·플레이어·패널, 얇은 테두리, 하늘색 버튼, 기존 Pretendard와 벡터 아이콘.
- 상단 LP 브랜드 마크·연결 상태·최소화/최대화/닫기, 상단 끌기 이동 및 가장자리 크기 조절. 홈을 처음 화면으로 표시합니다.
- 홈/함께 듣기/검색/차트/마이페이지/좋아하는 곡/최근 들은 음악/재생목록/설정 메뉴. 최근 음악과 재생목록은 기존 데이터와 보관함을 재사용합니다.
- 하단 개인 재생바의 커버·제목·가수·좋아요·셔플·이전/재생/다음·반복·진행바·시간·음량·음소거·목록. 기존 함께 듣기 복귀와 공유 제어 구분도 유지합니다.
- 재사용 `LpView`: 원형 음반, 동심원 홈, 중앙 라벨, 빛 반사, `setCoverImage(Image)` 앨범 이미지 지원. 실제 재생 중 10초에 한 바퀴 회전하며 일시정지 때 각도를 유지합니다. 홈과 확장 플레이어에 사용합니다.
- 설정에서 애니메이션 ON/OFF. Rotate/Fade/Scale/Translate/Timeline 등 JavaFX 기본 기능만 사용합니다. 숨긴 페이지·최소화 창의 LP는 멈추며 전환 취소 후 오래된 콜백이 새 화면을 숨기지 않도록 처리합니다. 재생·네트워크 타이머는 애니메이션 설정과 독립적입니다.

테마와 모션 선택은 각 클라이언트 데이터 폴더의 `appearance.properties`에 원자적으로 저장합니다. 계정·음악 보관함 파일과 분리되어 있고 비밀번호를 포함하지 않습니다. 테마 변경은 기존 노드의 CSS 토큰만 갱신하며 Scene/MediaPlayer/로그인/서버 연결을 재생성하지 않습니다.

| 테마 | 패널 불투명도 | 배경 블러 radius |
|---|---:|---:|
| Midnight | 0.48 | 56 |
| Lavender | 0.72 | 48 |
| Sunset | 0.64 | 52 |
| Ocean | 0.72 | 48 |
| Aurora | 0.64 | 56 |
| Pearl | 0.64 | 40 |

밝은 테마에는 배경 전용 흰색 veil 0.32와 어두운 글자를 사용합니다. JavaFX의 GaussianBlur는 배경 도형에만 적용하며 글자·버튼은 흐리지 않습니다. 일반 글자/보조 글자의 대표 배경 대비 4.5:1 이상을 계산 검사했습니다. 표본 대비 검사이며 모든 렌더링 픽셀의 접근성 인증을 의미하지 않습니다.

## 변경 파일

| 파일 | 역할 |
|---|---|
| `ui/GlassTheme.java`, `ui/ThemeManager.java` | 6개 팔레트, 공통 색상 토큰, 대화상자 포함 테마 적용 |
| `ui/AppearanceSettings.java` | 테마·모션 저장과 복구 |
| `ui/GlassBackground.java` | 고정 투명도·블러의 배경 |
| `ui/LpView.java` | 회전·가시성·앨범 이미지 지원 LP |
| `ui/AnimationPolicy.java`, `ui/Motion.java`, `ui/TrackCover.java` | 공통 모션 제어, 재사용·취소·정리 |
| `ui/WindowChrome.java` | 창 버튼·끌기·가장자리 크기 조절 |
| `SyncMusicApp.java` | 기존 화면에 공통 shell/메뉴/설정/재생바 연결 |
| `controller/HomeController.java`, `view/home.fxml`, `midnight.css` | 시안 기반 홈·공통 디자인 |
| `AppearanceSettingsTest.java`, `DesktopSmokeTest.java` | 저장·대비·실제 두 창의 재생 유지와 UI 회귀 |

클라이언트 Java 파일은 `syncmusic-client/src/main/java/syncmusic`, 리소스는 `syncmusic-client/src/main/resources/syncmusic`, 테스트는 `syncmusic-integration-tests/src/test/java/syncmusic` 아래에 있습니다. 서버·MySQL 스키마·TCP/TLS/Audius 코드는 이번 단계에서 수정하지 않았습니다.

## 실행과 검사

최종 결과: **BUILD SUCCESS / 테스트 3개 성공 / 실패 0 / 오류 0 / 건너뜀 0**, 45.160초. `AppearanceSettingsTest` 2개와 실제 두 창을 사용하는 `DesktopSmokeTest` 1개를 실행했습니다. JDK 17.0.21.1 / JavaFX 17.0.12 / Windows / 별도 MySQL 환경입니다. 이번 단계에서 전체 85개 검사를 재실행한 결과는 아닙니다. [최종 결과 기록](glass/test-result.txt)을 첨부합니다.

IntelliJ의 프로젝트와 실행 구성을 그대로 사용합니다. **설정 → 테마**에서 선택하면 즉시 바뀝니다. 화면 설정 저장 위치는 `syncmusic.data` 아래이며 기존 실행 방식과 같습니다.

```powershell
# JDK 17, 별도 테스트 MySQL 환경변수를 설정한 상태
.\mvnw.cmd -Dsyncmusic.mysql=true -Dsyncmusic.desktop=true -Dtest=AppearanceSettingsTest,DesktopSmokeTest verify
```

실제 검사: 환경 설정 round-trip·잘못된 테마 fallback·기존 보관함 보존·6개 테마 대비, JavaFX 두 창의 공유/개인 재생·채팅·드래그·저장 대화상자 회귀, 테마 변경 중 Scene/계정/MusicClient/MediaPlayer 동일성 및 PLAYING 유지, LP 회전/일시정지/숨김/모션 OFF, 음소거 복구, 최근/재생목록 메뉴를 확인합니다. 운영 DB와 분리된 localhost:33317/syncmusic_test를 사용합니다.

## 화면

실제 JavaFX 창의 테스트 데이터 화면입니다. 시안의 상용 음악을 앱에 임의로 등록하지 않았습니다. 데이터가 많거나 창이 작으면 본문만 스크롤되고 사이드바·하단 재생바는 유지됩니다.

![Midnight](glass/glass-midnight.png)

[Lavender](glass/glass-lavender.png) · [Sunset](glass/glass-sunset.png) · [Ocean](glass/glass-ocean.png) · [Aurora](glass/glass-aurora.png) · [Pearl](glass/glass-pearl.png) · [작은 창](glass/glass-compact.png) · [설정](glass/glass-settings.png)

## 범위와 남은 확인

이번 작업은 1단계 공통 UI에 한정합니다. 기존 재생 데이터와 기능을 유지하며 2단계 이후의 페이지별 신규 기능은 추가하지 않았습니다. 앨범 이미지가 없는 곡은 기존 벡터 커버/LP 라벨을 사용합니다. LP 이미지 표시 API는 제공하지만 음악 메타데이터에서 새 앨범 이미지를 수집하는 기능은 추가하지 않았습니다.

다른 실제 PC·모든 DPI·다중 모니터에서의 창 이동/리사이즈는 추가 확인이 필요합니다. 이번 UI 변경 후 외부 Audius 서비스 및 TLS 네트워크 검사를 재실행하지 않았으며 과거 결과를 새 검증으로 주장하지 않습니다. 이번 화면은 실제 JavaFX 검사이며 taste-skill의 웹 전용 검사 실행 결과는 아닙니다.
