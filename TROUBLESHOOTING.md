# 문제 해결

| 증상 | 확인 순서 |
|---|---|
| 서버 실행 시 DB 버전 오류 | 운영 DB 백업 → DDL 계정으로 migrate-db.cmd --baseline-existing → 일반 실행 계정 복원 |
| 오프라인 / Connection refused | 서버 하나가 실행 중인지, 실제 주소·5555, 포트 LISTENING, 방화벽 확인 |
| 채팅은 되지만 파일이 안 옴 | 5556 연결, 파일 토큰, MySQL BLOB, max_allowed_packet, TLS SAN 확인 |
| TLS 저장소/인증서 오류 | server.cer 위치와 실제 서버 인증서 지문·유효기간·접속 주소 SAN 확인. 검증을 끄지 않음 |
| New-NetFirewallRule 액세스 거부 | Windows 시작 메뉴에서 PowerShell을 관리자 권한으로 실행. 서버 앱 자체에는 관리자 권한 불필요 |
| 같은 Wi-Fi인데 실패 | 서버 내부 IP, 네트워크 격리/AP isolation, 게스트 Wi-Fi, Private 프로필 규칙 확인 |
| 다른 Wi-Fi에서 실패 | 공인 IP, 이중 NAT의 두 단계 5555/5556 전달, CGNAT, 외부 친구 IP 방화벽 범위 확인 |
| 마이페이지 곡이 방에서 안 바뀜 | 정상 동작. 개인 재생은 방에 영향을 주지 않음. 공유 아이콘 사용 |
| 일반 참여자가 다음 곡을 못 누름 | 방 기본 권한 HOST. 방장이 ALL로 변경하면 공동 제어 가능 |
| 업로드 한도 | 파일 크기/사용자 누적 업로드 용량 확인. 목록 삭제는 원본 파일 용량을 회수하지 않음 |
| Audius 검색 실패 | 서버 로그인·인터넷 연결·서비스 상태 확인. 검색은 서버, 스트리밍은 클라이언트 인터넷 필요 |
| 자동 재접속 종료 | 최대 10회, TLS/인증 실패는 즉시 중단. 설정에서 다시 로그인 |
| Windows JDK 25 네이티브 오류 | 이 작업 환경에서 소켓/GUI 종료 중 INVALID_HANDLE 발생. 검증된 JDK 17로 실행. 원인을 앱 로직으로 단정하지 않음 |
| 테스트 keytool 한글 로그 오류 | Java 17 Windows 기본 인코딩으로 읽도록 테스트 보완. 인증서 검증을 생략하지 않음 |

`check-server.ps1 -Server 주소 -Port 5555`는 TCP 도달만 확인하며 TLS 로그인 성공을 보장하지 않습니다. localhost 진단은 http://127.0.0.1:9090/health 및 /metrics. health는 프로세스 liveness이며 DB 상태를 보장하는 readiness가 아닙니다.
