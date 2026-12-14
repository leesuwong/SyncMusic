# SyncMusic Web · 무료 테스트

Render에서 이 저장소의 web-beta 브랜치를 선택합니다. Blueprint 사용 시 render.yaml을 선택하세요. Web Service로 직접 만들 때는 Docker, Free, Singapore, /healthz, 자동 배포 끄기를 선택합니다. 카드나 유료 리소스는 필요하지 않은 구성입니다.

배포 후 서비스 기본 주소의 /login 에서 게스트로 계속하기를 누릅니다. 두 브라우저에서 서로 다른 닉네임으로 함께 듣기를 테스트하세요. 마이페이지 → 내 음악에서 개인 음악을 업로드합니다. 공개 방에 개인정보를 입력하지 마세요.

이 브랜치의 Docker 기본 설정은 Render 프록시 뒤에서만 사용합니다. HTTPS와 WSS를 사용하며 서버 인스턴스는 하나입니다. 메모리 H2를 사용하므로 절전, 재시작, 재배포 시 데이터가 초기화됩니다. 외부 DB나 SMTP 비밀값을 설정하지 마세요. 영구 운영용이 아닙니다.

로컬 개발은 web에서 npm ci 및 npm run build 후 server에서 mvn package를 실행하고 java -jar target/syncmusic-web-2.0.0.jar 로 시작합니다. 기본 접속 주소는 http://127.0.0.1:18763 입니다.
