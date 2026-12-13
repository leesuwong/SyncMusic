# 변경 기록

## 2.0.0 작업 버전 — 2026-11-27

- 기존 단일 프로젝트를 common/server/client/integration-tests Maven 모듈로 분리.
- 메시지 중간 문자 삭제형 채팅을 가변 높이 ListView·500개 메시지 보관·Unicode 검증으로 변경.
- 방별 영구 재생목록, ID 기반 방장 권한/양도/강퇴/삭제, HOST/ALL, 셔플·반복.
- 개인 전용 하단/확장 플레이어, 홈 최근 곡/오늘 인기/활성 방, 일간·주간·전체 차트.
- HikariCP, Flyway, Repository, Caffeine, Command/State/Observer/Strategy 적용.
- Envelope v6, TLS 제어·파일 채널, 단일 사용 resume 토큰과 자동 재접속, 요청 제한.
- 방별 직렬 mailbox와 독립 작업 풀, 느린 DB 작업이 다른 방 채팅을 막지 않는 테스트.
- 서버 경유 온라인 검색, SearchController/FXML, 오래된 검색 응답·타임아웃 처리.
- Micrometer JVM/요청/풀/캐시/파일 지표와 로컬 진단.
- PBKDF2 600,000회 및 기존 해시 로그인 시 업그레이드, 사용자 업로드 용량 제한.
- Java 17 Windows 휴대용 클라이언트 생성 도구, 공개 인증서만 사용하는 TLS 설정.
- Docker/CI/release 설정과 한국어 문서 추가. 실행 검증 범위는 VERIFICATION 참조.

원본은 baseline Git 커밋과 별도 작업 백업으로 보존했습니다. 운영 DB 데이터는 변경하지 않았습니다. 전체 지시서 미완료 항목은 docs/IMPLEMENTATION_STATUS.md에 별도 기록합니다.
