# SyncMusic Web · 무료 테스트

Render에서 이 저장소의 web-beta 브랜치를 선택합니다. Blueprint 사용 시 render.yaml을 선택하세요. Web Service로 직접 만들 때는 Docker, Free, Singapore, /healthz, 자동 배포 끄기를 선택합니다. 카드나 유료 리소스는 필요하지 않은 구성입니다.

배포 후 서비스 기본 주소의 /login 에서 게스트로 계속하기를 누릅니다. 두 브라우저에서 서로 다른 닉네임으로 함께 듣기를 테스트하세요. 마이페이지 → 내 음악에서 개인 음악을 업로드합니다. 공개 방에 개인정보를 입력하지 마세요.

이 브랜치의 Docker 기본 설정은 Render 프록시 뒤에서만 사용합니다. HTTPS와 WSS를 사용하며 서버 인스턴스는 하나입니다. 메모리 H2를 사용하므로 절전, 재시작, 재배포 시 데이터가 초기화됩니다.

## 영구 저장 및 회원가입

Render 환경변수에 SPRING_PROFILES_ACTIVE=render,tidb 와 SYNC_DB_HOST, SYNC_DB_USER, SYNC_DB_PASSWORD를 함께 지정합니다. 호스트만 입력하고 포트는 4000입니다. 전용 빈 데이터베이스 syncmusic을 먼저 만듭니다. 이름 변경 시 SYNC_DB_NAME을 지정합니다. Flyway가 테이블을 생성합니다. DB 접속 실패 시 임시 DB로 전환하지 않습니다. 기존 메모리 테스트 기록은 이전되지 않습니다.

Brevo 발신자를 인증하고 SYNC_MAIL_FROM에 해당 이메일을, BREVO_API_KEY에 서버 전용 키를 지정합니다. 비밀값은 Render 환경 설정에서만 입력하세요. 인증번호는 5분간 유효하며 재시작 시 진행 중인 인증은 다시 요청해야 합니다. 회원가입 완료 후 서버 재시작 전후 로그인과 재생목록을 확인합니다.

로컬 개발은 web에서 npm ci 및 npm run build 후 server에서 mvn package를 실행하고 java -jar target/syncmusic-web-2.0.0.jar 로 시작합니다. 기본 접속 주소는 http://127.0.0.1:18763 입니다.
