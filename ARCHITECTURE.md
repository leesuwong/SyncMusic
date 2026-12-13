# 설계와 실제 구현

기존 MusicServer, MusicClient, Room, Message, Wire, PlaybackClock과 Midnight UI를 유지하며 확장했습니다. Spring/ORM을 도입하지 않고 Java 소켓·JDBC·JavaFX를 사용합니다. 전체 화면과 모든 명령의 분리는 아직 완료되지 않았으며 아래 그림은 실제 적용된 경계입니다.

## 시스템과 모듈

```mermaid
flowchart LR
 Client[JavaFX Client] <-->|TLS 5555 JSON| Server[MusicServer]
 Client <-->|TLS 5556 binary| Files[FileTransferServer]
 Server --> Store[MusicStore / RoomRepository / SessionRepository]
 Files --> Store
 Store --> Pool[HikariCP + JDBC]
 Pool --> DB[(MySQL)]
 Server --> Search[Audius HTTPS 검색]
 Client --> Stream[Audius HTTPS 스트림]
 Stream --> Proxy[localhost AudioStreamProxy]
 Proxy --> Media[단일 MediaPlayer]
 Server --> Metrics[localhost Micrometer 진단]
```

```mermaid
flowchart BT
 server[syncmusic-server] --> common[syncmusic-common]
 client[syncmusic-client] --> common
 tests[syncmusic-integration-tests] --> server
 tests --> client
 tests --> common
```

## 서버 계층과 동시성

```mermaid
flowchart TD
 Wire[Wire / Transport] --> Peer[Peer bounded incoming / outgoing]
 Peer --> Dispatcher[CommandDispatcher]
 Dispatcher --> Handlers[Chat / Playback / Playlist / Ranking handlers]
 Handlers --> Port[CommandContext]
 Port --> Domain[Room / PlaybackQueue]
 Port --> Service[ChartService / MusicStore]
 Service --> Repos[RoomRepository / SessionRepository]
 Repos --> JDBC[JDBC implementations]
 JDBC --> Pool[HikariCP]
```

연결마다 들어오는 명령은 최대 64개, 나가는 메시지는 128개의 bounded queue를 사용합니다(정확한 상수는 Peer 생성부 참조). 인증·방 이동은 단일 control executor, 방 안 명령은 방별 SerialExecutor mailbox와 8개 worker를 사용합니다. 하나의 방에서 SQL이 지연돼도 다른 방 채팅은 독립 실행됩니다. 방별 작업은 순서를 유지하고 중복 tick을 합칩니다. 파일은 별도 4개 worker/8개 대기, 외부 검색은 2개 worker/16개 대기입니다.

DB 커넥션은 pool에서 짧게 빌리고 try-with-resources로 반환합니다. 큰 BLOB 다운로드는 청크를 읽은 뒤 DB 연결을 먼저 반환하여 느린 소비자 때문에 풀을 장기 점유하지 않습니다. 느린 소켓 읽기·쓰기·파일 총시간 제한과 큐 포화 종료 정책을 둡니다.

## 클라이언트 계층과 패턴

```mermaid
flowchart TD
 MusicClient --> Events[ClientEvents typed generation event]
 Events --> FX[Platform.runLater]
 FX --> App[SyncMusicApp orchestration]
 App --> Controllers[Home / Chat / Search / Settings / RoomControls FXML]
 App --> Other[기존 MyPage / Ranking / Settings / Player 구성]
 App --> Personal[개인 PlaybackStateMachine]
 App --> Shared[공유 PlaybackStateMachine]
 Personal --> Queue[개인 PlaybackQueue]
 App --> Cache[FileTransferClient cache]
```

- Command: 실제 명령을 등록된 handler로 분기하고 공통 권한 검사를 CommandContext로 호출합니다. 인증·방 관리·개인 명령 일부는 아직 MusicServer에 남아 있습니다.
- State: 개인/공유 각각 IDLE, LOADING, READY, PLAYING, PAUSED, BUFFERING, STOPPED, ERROR. 세션 ID를 검사하여 이미 폐기한 MediaPlayer의 콜백과 중복 종료를 거부합니다.
- Observer: ClientEvents의 generation 이벤트를 FX executor로 전달하며 이전 접속 이벤트를 거릅니다. 재생 상태 observer가 버튼 상태를 갱신합니다.
- Strategy: 순차/셔플 순서와 반복 OFF/ALL/ONE, 셔플 cycle 중 중복 방지, 실제 방문 이력에 따른 이전 곡.
- Repository: RoomRepository, SessionRepository를 DB에서 분리하고 실제 JDBC 및 InMemory room 구현을 제공합니다. MusicStore는 기존 DAO들의 서버 접근 포트입니다.

```mermaid
stateDiagram-v2
 [*] --> IDLE
 IDLE --> LOADING: 곡 선택
 LOADING --> READY: 미디어 준비
 READY --> PLAYING: play
 PLAYING --> PAUSED: pause
 PAUSED --> PLAYING: resume
 PLAYING --> BUFFERING: stalled
 BUFFERING --> PLAYING: playing
 PLAYING --> STOPPED: 종료
 STOPPED --> LOADING: 다음 곡
 LOADING --> ERROR: 준비 실패
 PLAYING --> ERROR: 재생 실패
```

## 시퀀스

```mermaid
sequenceDiagram
 participant C as Client
 participant S as Server
 participant D as MySQL
 C->>S: TLS + LOGIN(requestId)
 S->>D: 계정/해시 조회
 S->>S: PBKDF2 검증 (DB 연결 반환 후)
 S->>D: 필요 시 해시 강화 / resume 해시 저장
 S-->>C: WELCOME + 파일 토큰 + resume 토큰
 C->>S: JOIN_ROOM
 S-->>C: 현재 방 목록/상태
```

```mermaid
sequenceDiagram
 participant C as Client
 participant F as File server
 participant D as MySQL
 C->>F: TLS + 토큰 + UPLOAD + metadata + bytes
 F->>F: 임시 파일 / SHA-256 / 형식 검사
 F->>D: 계정 잠금 + 용량 검사 + BLOB 트랜잭션
 F-->>C: 저장된 song ID
 C->>F: DOWNLOAD(song ID)
 loop 256 KiB 청크
 F->>D: 청크 조회 후 연결 반환
 F-->>C: bytes
 end
 C->>C: 해시 확인 / 캐시 완료
```

```mermaid
sequenceDiagram
 participant H as Host
 participant S as Room server
 participant C as Participants
 H->>S: PLAY_ITEM
 S-->>C: STATE(preparing, session)
 C->>C: 파일/온라인 미디어 준비
 C->>S: READY(session)
 S->>S: 세션당 한 번 기록
 S-->>C: STATE(startAt +500ms)
 C->>C: 시계 오차 보정 후 시작
```

```mermaid
sequenceDiagram
 participant A as Client A
 participant S as Room server
 participant B as Client B
 A->>S: CHAT(requestId, roomId, text)
 S->>S: 인증/참여/Unicode/요청 빈도 검증
 S-->>A: CHAT(server messageId, 인증된 작성자)
 S-->>B: 같은 이벤트 (해당 방만)
 A->>A: 확인된 입력만 비움
 B->>B: 가변 높이 셀 / 미읽음 표시
```

```mermaid
sequenceDiagram
 participant H as Host
 participant S as Server
 participant G as Guest
 H--xS: 연결 끊김
 S->>S: 30초 유예 시작
 alt 같은 user ID가 유예 내 복귀
 H->>S: RESUME
 S->>S: 방장 유지
 else 유예 만료 또는 명시적 퇴장
 S->>S: 가장 먼저 입장한 사용자 선택
 S-->>G: 방장 변경
 end
```

```mermaid
sequenceDiagram
 participant C as Client
 participant S as Server
 participant D as MySQL
 C--xS: 제어 연결 끊김
 C->>C: 개인 미디어 유지 / 공유 미디어 대기
 loop 최대 10회, jitter backoff
 C->>S: TLS + RESUME(token)
 S->>D: 토큰 해시 FOR UPDATE / 기존 삭제 / 새 토큰
 S-->>C: WELCOME(회전된 토큰) + 방 복구
 end
```

```mermaid
flowchart LR
 Public[server.cer 공개 인증서] --> Trust[Client PKIX trust]
 Private[server.p12 개인 키] --> TLS[Server JSSE TLS]
 Trust <-->|SAN / 유효기간 검사| TLS
 TLS --> Control[5555 제어]
 TLS --> Binary[5556 파일]
```

```mermaid
flowchart LR
 Internet[친구 PC] -->|5555 / 5556| Server[Docker server: non-root]
 Server -->|internal network 3306| DB[(MySQL volume)]
 Migrate[one-shot migrate] --> DB
 Cert[read-only server.p12] --> Server
 Server --> Logs[logs volume]
```

## 채팅 잘림의 원인

기존 TextArea는 전체 텍스트가 50,000자를 넘으면 앞의 10,000자를 문자 인덱스로 삭제했습니다. 메시지 경계나 Unicode surrogate 경계가 아니어서 한 메시지의 중간부터 남을 수 있었습니다. 원래 length-prefixed UTF-8/readFully 전송은 정상으로 확인했습니다. ChatController는 메시지 객체 단위 ListView, 가변 높이·줄바꿈·최근 500개 whole-message 제거로 고쳤습니다. 전송 전 길이 초과는 거부하며 내용을 임의로 잘라 보내지 않습니다.

## 운영상 비용과 한계

MySQL BLOB은 백업 일관성이 좋지만 DB/디스크 비용과 패킷 상한이 생깁니다. 방별 직렬 실행은 한 방의 순서 일관성을 주지만 그 방 자체의 느린 작업은 대기합니다. TLS와 PBKDF2는 연결/로그인 비용을 늘리므로 실제 환경에서 별도로 용량 계획을 해야 합니다. 로컬 100개 모사 연결은 인터넷 100명·실제 오디오 100개 출력의 성능 보장이 아닙니다.

추가 설계 선택은 [ADR](docs/ADR.md), 검증 범위는 [VERIFICATION](VERIFICATION.md)를 참조하세요.
