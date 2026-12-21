# SyncMusic 3.0.0 · Signature

같은 음악, 같은 순간.

## 로컬 실행
JDK 17, Maven 3.9, Node.js 22.12 이상과 npm이 필요합니다. 프로젝트 루트에서 아래 명령을 순서대로 실행합니다.

```powershell
Set-Location web
npm.cmd ci
npm.cmd run build
Set-Location ..
mvn.cmd -f server/pom.xml clean package
java -jar server/target/syncmusic-web-3.0.0.jar
```

[로그인](http://127.0.0.1:18763/login)에서 게스트로 시작할 수 있습니다. 기본 H2 데이터는 실행 폴더의 data에 저장됩니다. 기존 DB와 분리하려면 빈 폴더에서 실행하거나 JDBC 주소를 별도로 지정하세요. 서버는 Ctrl+C로 종료합니다.

환경변수 예시는 [환경 설정](environment.example)에서 확인하세요. 메일 발송은 인증된 발신 주소와 키 또는 TLS SMTP 설정이 필요합니다. 실제 값을 프로젝트 파일에 기록하지 마세요. Render 임시 메모리 DB에서는 가입과 비밀번호 재설정이 비활성화됩니다. 정책 문서는 검토 단계입니다.

## 검증
빌드 후 Windows에서 JAVA_HOME을 JDK 17로 지정하고 web 폴더에서 `npx.cmd playwright-core install chromium`을 실행합니다. 프로젝트 루트로 돌아와 `node docs/mail-test.cjs`와 `node docs/check.cjs`를 각각 실행합니다. 테스트 서버는 루프백 주소와 별도 메모리 DB를 사용합니다. Chromium은 테스트 전용 WAV와 예시 커버를 사용합니다. 자동 검사에는 인증 정보나 실제 외부 메일 발송이 필요하지 않습니다. 운영용 환경변수가 없는 개발 셸에서 실행하세요.

## 웹 테스트 운영 참고

Render에서 이 저장소의 web-beta 브랜치를 선택합니다. Blueprint 사용 시 render.yaml을 선택하세요. Web Service로 직접 만들 때는 Docker, Free, Singapore, /healthz, 자동 배포 끄기를 선택합니다. 카드나 유료 리소스는 필요하지 않은 구성입니다.

배포 후 서비스 기본 주소의 /login 에서 게스트로 계속하기를 누릅니다. 두 브라우저에서 서로 다른 닉네임으로 함께 듣기를 테스트하세요. 마이페이지 → 내 음악에서 개인 음악을 업로드합니다. 공개 방에 개인정보를 입력하지 마세요.

이 브랜치의 Docker 기본 설정은 Render 프록시 뒤에서만 사용합니다. HTTPS와 WSS를 사용하며 서버 인스턴스는 하나입니다. 메모리 H2를 사용하므로 절전, 재시작, 재배포 시 데이터가 초기화됩니다.

## 영구 저장 및 회원가입

Render 환경변수에 SPRING_PROFILES_ACTIVE=render,tidb 와 SYNC_DB_HOST, SYNC_DB_USER, SYNC_DB_PASSWORD를 함께 지정합니다. 호스트만 입력하고 포트는 4000입니다. 전용 빈 데이터베이스 syncmusic을 먼저 만듭니다. 이름 변경 시 SYNC_DB_NAME을 지정합니다. Flyway가 테이블을 생성합니다. DB 접속 실패 시 임시 DB로 전환하지 않습니다. 기존 메모리 테스트 기록은 이전되지 않습니다.

Brevo 발신자를 인증하고 SYNC_MAIL_FROM에 해당 이메일을, BREVO_API_KEY에 서버 전용 키를 지정합니다. 비밀값은 Render 환경 설정에서만 입력하세요. 인증번호는 5분간 유효하며 재시작 시 진행 중인 인증은 다시 요청해야 합니다. 회원가입 완료 후 서버 재시작 전후 로그인과 재생목록을 확인합니다.

로컬 개발은 web에서 npm ci 및 npm run build 후 server에서 mvn package를 실행하고 java -jar target/syncmusic-web-3.0.0.jar 로 시작합니다. 기본 접속 주소는 http://127.0.0.1:18763 입니다.

## 추가 통합 검사
운영 환경변수를 사용하지 않는 새 PowerShell에서 빌드 후 실행합니다. 예시는 Windows 기준입니다. 테스트는 운영 서비스에 연결할 필요가 없습니다. 실음원 검사만 외부 공개 API와 CDN을 사용합니다.

- `node docs/check.cjs --slow-start`는 참가자의 첫 요청을 14초 지연시켜 방 재생을 자동으로 따라잡는지 확인합니다.
- `node docs/live.cjs`는 로컬 서버와 브라우저 두 개로 Audius 공개 검색 및 재생을 검사합니다. 환경변수 SAMPLE_SECONDS를 120으로 설정하면 최대 120초 동안 두 브라우저의 재생 위치 차이를 기록합니다. 외부 제공처의 상태와 선택한 곡 길이에 영향을 받습니다. 브라우저는 음소거 상태입니다.
- `./docs/legacy.ps1`은 MYSQL_BIN에 지정한 MySQL 8.4 bin 디렉터리와 JAVA_HOME을 사용합니다. 로컬 33764 포트와 18768 포트가 비어 있어야 합니다. server/target 아래에 새 테스트 인스턴스를 만들고, docs/compat의 구버전 사용자·스키마 코드를 빌드한 후 HTTPS 로그인, 관리자 권한, 업로드와 파일 접근 범위를 검사합니다. 테스트가 종료되면 MySQL 인스턴스를 종료합니다. 합성 데이터가 저장된 테스트 폴더는 다음 clean 빌드에서 제거됩니다. 기존 DB 경로를 사용하지 않습니다.

테스트 자료와 결과 파일은 배포 이미지에 넣지 마세요. 상세 결과와 제한 사항은 [검증 기록](docs/SYNCMUSIC_PROGRESS.md)에 있습니다.
