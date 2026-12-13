# SyncMusic 6단계 — 인증 화면 및 이메일 인증

검증일: 2026-11-28. 작업 대상은 `outputs/SyncMusic-Midnight-MySQL`입니다.
기존 JavaFX, TCP, TLS 인증서 검증, MySQL, PBKDF2 인증 구조를 유지했습니다.

## 구현

- 사이드바·재생바가 없는 로그인 화면, 왼쪽 공통 LP, 불투명 입력창, 비밀번호 표시/숨김, Enter 로그인, 중복 요청 방지.
- LP는 공통 10초 회전과 애니메이션 설정을 사용하며 숨겨진 화면에서는 정지합니다. 로그인 후 홈으로 약 300ms 페이드합니다.
- 실제 서버 응답으로 연결 가능 여부 표시 및 재시도. 인증 전 상태는 ‘서버 연결 가능 · 로그인 전’으로 구분합니다.
- 아이디 기억은 아이디만 저장합니다. 비밀번호·인증번호·재설정 권한을 설정 파일에 저장하지 않습니다.
- 이메일 인증 후 회원가입, 인증된 가입 이메일을 통한 비밀번호 재설정. 기존 비밀번호를 표시하거나 복호화하지 않습니다.
- 기존 계정은 계속 로그인할 수 있으며 설정 → 계정 → 이메일 등록에서 현재 비밀번호 확인과 이메일 인증 후 이메일을 등록할 수 있습니다.
- 인증 전 새 비밀번호 및 완료 버튼 비활성화, 클라이언트와 서버에서 입력값 검증.
- 현재 서버 정책인 **8~128자**와 기존 PBKDF2 해시를 유지합니다. 시안의 문자 조합 정책은 추가하지 않았습니다.
- 로그아웃 시 기존 정리 경로로 음악방·플레이어·개인 상태를 정리합니다. 다른 계정 로그인 시 이전 상태가 노출되지 않는지 GUI 테스트했습니다.

## 보안 및 DB 변경

`syncmusic-server/src/main/resources/db/migration/V4__verified_email.sql`은 `users.email`, `users.email_verified_at`과 이메일 조회 인덱스를 추가합니다. 기존 행을 삭제하지 않습니다. 실제 사용자 DB에는 이번 작업에서 마이그레이션을 실행하지 않았습니다.

운영 DB를 백업한 다음 기존 DB 설정을 유지한 상태로 프로젝트를 빌드하고 `migrate-db.cmd` 또는 IntelliJ의 기존 DB Migration 실행 구성을 실행하세요. 이후 서버를 실행합니다.

인증번호는 SecureRandom으로 만든 6자리이며, 서버 비밀키 기반 HMAC으로만 보관합니다. 인증번호 유효시간 5분, 재발송 대기 60초, 인증 시도 5회, 동일 목적·아이디·이메일 발송 1시간당 5회 제한입니다. IP 단위 발송 요청은 시간당 10회, 이메일 요청은 분당 30회로 추가 제한합니다. 재발송하면 이전 번호와 해당 재설정 권한은 무효화됩니다.

인증에 성공하면 2분간 유효한 일회성 권한을 발급합니다. 서버 메모리에는 권한 원문 대신 HMAC 키로 조회하며, 서버 재시작 시 미완료 인증은 만료됩니다. 기존 세션 테이블의 토큰을 삭제하고 해당 계정의 접속 중인 클라이언트도 종료합니다. 인증 및 비밀번호 평문을 로그에 출력하지 않습니다.

없는 계정과 이메일 불일치에 동일한 발송 안내를 반환하며, SMTP는 제한된 비동기 작업 큐에서 처리합니다. 기존 계정 존재 여부가 로그인 오류에 드러나지 않도록 공통 메시지와 더미 해시 검증을 사용합니다. 이메일 인증 없는 이전 `REGISTER` 통신 요청은 차단합니다.

## SMTP 설정 — IntelliJ

서버 실행 구성의 **Edit Configurations → Environment variables**에 아래 값을 넣습니다. 클라이언트 실행 구성에는 넣지 않습니다. 실제 값이 포함된 실행 구성을 공유하거나 Git에 올리지 마세요.

| 변수 | 값 |
|---|---|
| SYNCMUSIC_SMTP_HOST | 사용 중인 메일 제공자의 SMTP 호스트 |
| SYNCMUSIC_SMTP_PORT | STARTTLS는 보통 587, SSL은 보통 465 |
| SYNCMUSIC_SMTP_MODE | `starttls` 또는 `ssl` |
| SYNCMUSIC_SMTP_USER | SMTP 인증 사용자 |
| SYNCMUSIC_SMTP_PASSWORD | 제공자가 발급한 앱 비밀번호/SMTP 비밀번호 |
| SYNCMUSIC_SMTP_FROM | 발송 권한이 있는 이메일 주소 |
| SYNCMUSIC_EMAIL_HMAC_KEY | 암호학적으로 생성한 32바이트 이상 키의 Base64 |

형식은 루트의 `smtp.env.example`을 참고하세요. 예시 파일을 자동으로 읽지는 않습니다. 메일 제공자의 SMTP 사용 허용 및 발신자 인증이 필요할 수 있습니다. STARTTLS 필수 또는 SSL을 사용하며 서버 인증서와 호스트 이름 검증을 끄지 않습니다. Jakarta Mail 구현은 Angus Mail 2.0.3입니다.

PowerShell에서 현재 프로세스용 HMAC 환경변수 생성 예시:

```powershell
$keyBytes = New-Object byte[] 32
$rng = [Security.Cryptography.RandomNumberGenerator]::Create()
$rng.GetBytes($keyBytes)
$env:SYNCMUSIC_EMAIL_HMAC_KEY = [Convert]::ToBase64String($keyBytes)
$rng.Dispose()
```

이 명령은 키를 화면에 출력하지 않습니다. 환경변수는 그 PowerShell에서 시작한 프로세스에만 상속됩니다. 이미 실행 중인 IntelliJ에는 자동 적용되지 않으므로 IntelliJ 실행 구성에서는 별도로 안전하게 설정해야 합니다.

SMTP/HMAC 설정이 없으면 이메일 기능은 설정 필요 오류를 표시합니다. 기존 계정 로그인은 유지되지만 신규 가입과 재설정은 인증을 우회하여 진행하지 않습니다.

## 변경 파일

- 공통: `EmailAction.java`, `EmailResult.java`, `PasswordPolicy.java`.
- 서버: `auth/EmailService.java`, `auth/SmtpMail.java`, `MusicServer.java`, `db/UserDAO.java`, `db/JdbcMusicStore.java`, `db/PasswordHash.java`, 서버 `pom.xml`, V4 마이그레이션.
- 클라이언트: `auth/AuthGateway.java`, `auth/LoginPreferences.java`, `controller/AuthController.java`, `controller/PreferencesController.java`, `SyncMusicApp.java`, `ui/AppearanceSettings.java`, `midnight.css`.
- 테스트: `EmailSecurityTest.java`, `AuthViewChecks.java`, `MySqlIntegrationTest.java`, `DesktopSmokeTest.java`, `AudiusDesktopTest.java`의 계정 준비 경로.
- 문서: `smtp.env.example`, 이 보고서, README 링크, `docs/auth-v6` 실행 증거.

## 실제 검증

JDK 17 / Maven으로 격리된 실제 MySQL `127.0.0.1:33317/syncmusic_test`에서 검증했습니다. 실제 사용자 DB 데이터는 테스트에 사용하지 않았습니다.

- 전체 `verify`: **BUILD SUCCESS**, 테스트 99개, 실패 0, 오류 0, 통과 96, 선택 실행 3개 건너뜀.
- 실제 DB: V4 마이그레이션 및 기존 데이터 보존, 기존 계정 이메일 등록, 인증된 가입, 비밀번호 변경, 이전 비밀번호·세션 거부.
- 실제 TCP: 이메일 가입 → 로그인 → 이메일 비밀번호 재설정 → 접속 중 세션 종료 → 새 비밀번호 로그인.
- 보안: 미인증 이메일 재설정 거부, 현재 비밀번호 없는 이메일 등록 거부, 일반화된 응답, 번호 재사용/만료/오입력 제한/재발송/횟수 제한, 권한 만료 및 일회성 사용.
- JavaFX: 인증 전 메인 화면 숨김, 실제 서버 상태, Enter 로그인, 계정 전환 후 상태 정리, 기억 파일에 아이디만 존재, 애니메이션 OFF, 재설정 전 버튼 비활성화, Midnight/Pearl 화면 확인.
- 최종 GUI 단독 재검증: **BUILD SUCCESS**, 1개 통과. 초기 단독 실행은 두 창 생성·캡처 작업의 10초 대기 한도를 넘겨 실패했으며, 테스트 대기 한도를 30초로 조정한 후 통과했습니다. 최초 실패 로그도 `auth-v6/ui-initial-timeout.txt`에 보존했습니다.
- 최종 단독 실행의 JaCoCo 누적 데이터에는 이전 클래스와 불일치 경고가 있어 커버리지 수치는 보고하지 않습니다. 테스트 통과 여부와는 별개입니다.
- 기존 TLS 테스트 4개 통과, MySQL 통합 테스트 25개 통과, 이메일 보안 테스트 4개 통과.
- 선택 미실행: 외부 Audius 데스크톱 재생, Docker Testcontainers, 별도 부하 테스트. 일반 Audius 클라이언트 테스트는 통과했습니다.

전체 로그: [full-verify.txt](auth-v6/full-verify.txt). 마지막 입력 검증·상태 문구 보정 후 GUI 재검증 로그: [ui-verify.txt](auth-v6/ui-verify.txt).

## 실제 실행 화면

![로그인](auth-v6/auth-v6-login-ready.png)
![비밀번호 재설정](auth-v6/auth-v6-reset.png)
![회원가입](auth-v6/auth-v6-signup.png)
![Pearl 테마](auth-v6/auth-v6-pearl.png)

## 남은 검증 및 배포

**실제 SMTP 설정이 없어 외부 메일의 발송·수신 테스트는 미완료입니다.** 보안·TCP 테스트에서는 테스트용 메일 발송기를 주입해 인증 흐름을 검증했습니다. 실제 SMTP를 설정한 후 메일 수신과 제공자 측 발송 제한을 확인해야 합니다.

이번 결과는 위 작업 폴더에 적용되었습니다. 다른 폴더의 설치본이나 이전 ZIP은 갱신하지 않았습니다. 실제 사용자 DB에는 백업 후 V4 마이그레이션을 적용해야 합니다.
