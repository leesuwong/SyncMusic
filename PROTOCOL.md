# TCP 프로토콜 v6

제어 포트 기본 5555, 파일 포트 기본 5556. TLS 1.3/1.2를 두 채널에 동일하게 적용합니다. 명시적인 localhost 개발 모드만 평문을 허용하며 자동 하향 연결은 없습니다. 구버전 v5 클라이언트와 함께 쓰지 않습니다.

## 제어 프레임

4바이트 big-endian 길이 + UTF-8 JSON Envelope. 길이는 1~524,288바이트이며 readFully로 분할 프레임을 조립합니다.

```json
{"protocolVersion":6,"requestId":"UUID","errorCode":null,"revision":0,"timestamp":0,"payload":{"type":"CHAT","text":"안녕하세요"}}
```

위 JSON은 구조 설명용 축약 예입니다. 실제 Message DTO의 나머지 필드는 Jackson으로 직렬화합니다. Envelope의 requestId/revision은 payload와 일치해야 합니다. timestamp는 Unix epoch ms, 재생 동기화 serverTime/clientTime/startAt은 프로세스 단조 시계 ms입니다. 둘을 혼합하지 않습니다. 채팅 serverTime은 표시 시각 용도의 epoch ms입니다.

requestId는 클라이언트 명령 식별자이며 사용자 연결에서 최근 2,048개 완료 명령을 중복 방지합니다. 연결 간 영구 요청 중복 방지는 제공하지 않아 재접속 때 미확인 변경 명령을 자동 재전송하지 않습니다. messageId는 서버가 만든 채팅 이벤트 ID, playbackSessionId는 재생 집계 ID입니다. play_history의 UNIQUE 제약이 동일 재생 세션의 중복 집계를 막습니다.

| 명령 묶음 | 메시지 |
|---|---|
| 계정 | REGISTER, LOGIN, RESUME, WELCOME, BYE |
| 방 | CREATE_ROOM, JOIN_ROOM, LEAVE_ROOM, ROOM_LIST, ROOM_JOINED, ROOM_LEFT |
| 방 관리 | ROOM_SETTINGS(HOST/ALL, shuffle, OFF/ALL/ONE), RENAME_ROOM, TRANSFER_HOST, KICK, DELETE_ROOM |
| 목록 | ADD_SONG, REMOVE_ITEM, REORDER_ITEM, LIST_PLAYLIST, PLAYLIST |
| 재생 | PLAY_ITEM, PLAY, PAUSE, SEEK, NEXT, PREVIOUS, READY, SYNC, STATE |
| 채팅·연결 | CHAT, SYSTEM, PING, PONG |
| 개인 | COLLECTIONS, CREATE_COLLECTION, RENAME_COLLECTION, DELETE_COLLECTION, PERSONAL_ITEMS, PERSONAL_PLAY, PERSONAL_SESSION, PERSONAL_STARTED |
| 검색·차트 | SEARCH_ONLINE, SEARCH_RESULTS, IMPORT_ONLINE, ONLINE_IMPORTED, ONLINE_ERROR, RANKINGS, HOME |

방 변경 명령은 현재 roomId를 검증합니다. 검색 결과는 Message.playlist에 metadata-only PlaylistItem 목록으로 반환합니다. 검색 오류는 requestId가 같은 ERROR입니다. 임포트 후 재생/저장/공유 선택은 ONLINE_IMPORTED로 완료합니다.

## 재생 준비

서버가 곡과 세션을 선택 → STATE(preparing) → 클라이언트 파일 확보/미디어 준비 → READY(세션 ID) → 서버가 준비된 대상 확인 → 500ms 뒤 startAt 예약. 준비 제한은 60초입니다. 자동 다음 곡도 같은 절차를 사용합니다. RTT 표본을 이용한 PlaybackClock과 클라이언트 drift 보정으로 재생 위치를 맞춥니다. 모든 PC의 실제 오디오 출력 시각 일치는 별도 하드웨어 측정이 필요합니다.

## 재접속

1/2/4/8/16/30초 기반 ±20% jitter, 최대 10회. 로그인 시 발급된 12시간 resume token은 클라이언트 메모리에만 보관하고 DB에는 SHA-256 해시만 저장합니다. RESUME마다 단일 사용 토큰을 회전하며 파일 토큰도 새로 발급합니다. 인증·TLS 실패와 수동 로그아웃은 재시도하지 않습니다. 서버가 토큰을 회전한 직후 응답이 유실된 경우 다시 로그인이 필요할 수 있습니다.

## 파일 채널 SMF2

TLS 연결 후 DataOutputStream.writeUTF 형식의 SMF2, operation, 로그인 파일 토큰. UPLOAD는 음악 메타데이터 JSON·길이·바이트, DOWNLOAD는 song ID를 전달합니다. 응답 OK/ERROR 이후 메타데이터와 길이가 따라옵니다. 바이너리를 JSON에 넣지 않습니다. SHA-256·길이·형식 검증, 크기 상한, 부분 파일 정리, 계정당 2개 동시 전송을 적용합니다. 업로드는 임시 파일 검증 후 DB 트랜잭션으로 저장합니다.
