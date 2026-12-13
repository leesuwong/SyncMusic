# 실행과 배포

## IntelliJ

루트 pom.xml을 Open → Maven 동기화 → Project SDK/Maven Runner JRE 17. 상단 실행 구성에서 SyncMusic Server 또는 SyncMusic Client를 선택합니다. 서버를 IntelliJ에서 실행하면 별도 서버 CMD는 필요 없습니다. 서버 작업 디렉터리는 프로젝트 루트입니다.

같은 PC에서 개발할 때는 **SyncMusic Server Local**과 **SyncMusic Client Local** 구성을 사용합니다. **SyncMusic DB Migration**은 최초 설치·버전 업그레이드 때만 실행합니다. 기존 8개 테이블의 업그레이드는 이 구성의 Program arguments에 `--baseline-existing`를 추가하고 DDL 권한 계정으로 실행합니다. 평소 서버 실행에는 CRUD 계정을 사용합니다. 이 설정에는 실제 비밀번호가 들어 있지 않습니다.

처음 한 번 DB 생성·마이그레이션·TLS 설정을 마친 뒤에는 MySQL 서비스와 서버 실행만 하면 됩니다. 방화벽 규칙도 매번 추가하지 않습니다. 기존 운영 DB는 아직 마이그레이션하지 않았으므로 DATABASE.md 절차가 먼저입니다.

## 같은 PC에서 빠른 확인

db.properties 설정 및 마이그레이션 후 server-local.cmd, client-local.cmd. 이 두 스크립트는 의도적으로 localhost 평문 개발 모드를 지정합니다. 다른 PC에서 이 모드로 접속할 수 없습니다.

## 다른 PC·외부 친구와 TLS 연결

PowerShell에서 `generate-tls-cert.ps1`을 실행합니다. localhost뿐 아니라 실제로 접속할 DNS 이름 또는 IP를 SAN에 포함하세요. 아래 주소는 실제 값으로 교체하는 자리 표시자입니다.

```powershell
.\generate-tls-cert.ps1 -DnsNames @('localhost','music.example.com') -IpAddresses @('127.0.0.1','192.168.0.10')
$env:SYNCMUSIC_TLS_KEYSTORE=(Resolve-Path .\certificates\server.p12).Path
# 서버 저장소 비밀번호는 환경변수 또는 IntelliJ 실행 환경변수에 설정합니다.
$env:SYNCMUSIC_TLS_KEYSTORE_PASSWORD='인증서_생성시_설정한_비밀번호'
.\server.cmd 5555 0.0.0.0
```

SYNCMUSIC_FILE_PORT 기본 5556, SYNCMUSIC_DIAGNOSTICS_PORT 기본 9090. 다른 포트를 쓰면 방화벽·라우터·클라이언트도 맞춥니다. 서버 시작 오류가 있으면 콘솔과 logs를 확인하세요.

친구에게 **Windows 클라이언트 폴더 전체**와 공개 **server.cer**를 전달합니다. server.cer를 SyncMusic.cmd(또는 EXE) 옆에 놓고 실행 → 설정 → 실제 서버 주소/5555 입력 → 가입/로그인. Java/MySQL/Docker 설치가 필요 없습니다. server.p12, db.properties, DB 백업은 전달하지 않습니다.

소스 프로젝트에서 client.cmd/IntelliJ로 실행할 때는 `SYNCMUSIC_TLS_CERTIFICATE=공개인증서의_절대경로`를 설정합니다. PKCS12 신뢰 저장소를 사용할 경우 SYNCMUSIC_TLS_TRUSTSTORE와 SYNCMUSIC_TLS_TRUSTSTORE_PASSWORD를 대신 설정할 수 있습니다.

같은 Wi-Fi: 서버 PC의 내부 IPv4를 입력합니다. 다른 Wi-Fi: 서버 측 공인 IP/DNS를 입력합니다. H614G → GW-HF611K 이중 NAT는 상위 장비에서 하위 공유기로, 하위 공유기에서 서버 PC로 **TCP 5555/5556**이 모두 전달돼야 합니다. CGNAT 환경이면 라우터 설정만으로 연결되지 않을 수 있습니다. 이 작업에서는 실제 라우터 설정을 변경하지 않았습니다.

서버 관리자 PowerShell에서 방화벽 규칙을 한 번 설정합니다. 기본 LocalSubnet은 같은 네트워크만 허용합니다. 외부 친구 주소가 필요하면 RemoteAddress에 해당 공인 IP를 지정합니다. 전체 방화벽을 끄지 않습니다.

```powershell
.\allow-server-firewall.ps1 -Port 5555 -FilePort 5556 -Profile Private
# 제거:
.\remove-server-firewall.ps1 -Port 5555 -FilePort 5556 -Profile Private
```

## Windows 배포본 생성

JDK 17, 빌드 완료 상태에서 `powershell -ExecutionPolicy Bypass -File scripts/Package-Windows.ps1`를 실행합니다. jpackage app-image와 Java 런타임을 포함한 dist/SyncMusic-Windows-2.0.0.zip을 만듭니다. 기존 dist/SyncMusic이 있으면 덮어쓰지 않으며 새 Destination을 지정합니다. 공개 인증서도 자동 포함하지 않으므로 서버 운영자가 별도로 전달합니다. 이 작업 환경에서는 jpackage의 폴더 쓰기 검사에 실패하여 `-PortableOnly`로 jlink 런타임과 SyncMusic.cmd를 포함한 ZIP을 실제 생성했습니다. EXE 방식은 아직 미검증입니다.

## Docker

.env.example을 .env로 복사하여 비밀번호를 설정하고 certificates/server.p12를 준비합니다. `docker-start.cmd` / `docker-stop.cmd`. Compose는 MySQL 준비 → 일회성 migrate 작업 → CRUD 계정의 서버 순서로 시작합니다. DB 3306은 내부 네트워크에만 있고 5555/5556만 외부에 공개합니다. 일반 종료 시 볼륨을 삭제하지 않습니다. `down -v`는 데이터를 삭제하므로 사용하지 않습니다.

Docker/Testcontainers와 GitHub Actions는 구성 파일을 제공하지만 이 PC에서는 실행 검증하지 못했습니다. tag v* 워크플로는 Windows 런타임 ZIP과 서버 파일을 Actions artifact로 생성하며 외부 서버에 자동 배포하지 않습니다.

## 외부 접속 수동 검사

두 실제 PC에서 각각 로그인 → 같은 방 입장 → 긴 한글/이모지 채팅 → 파일 추가/다운로드 → 재생/일시정지/탐색 → 다른 방의 독립 재생 → 개인 재생 중 채팅 → 네트워크 끊기/복구 → 서버 재시작 → 방장 30초 유예/이전 → TLS 주소 불일치 거부를 확인합니다. 결과에 localhost, 같은 Wi-Fi, 다른 Wi-Fi를 구분해서 기록하세요. 외부 PC 실측은 아직 미검증입니다.
