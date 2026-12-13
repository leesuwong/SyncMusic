package syncmusic;

import syncmusic.db.*;
import syncmusic.model.*;
import syncmusic.network.dispatcher.CommandDispatcher;
import syncmusic.network.handler.*;
import syncmusic.online.AudiusClient;
import syncmusic.playback.PlaybackQueue;
import syncmusic.repository.RoomRepository;
import syncmusic.transfer.FileTransferServer;

import java.io.*;
import java.net.*;
import java.sql.SQLException;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

public final class MusicServer implements AutoCloseable {
    private static final org.slf4j.Logger LOG =
            org.slf4j.LoggerFactory.getLogger(MusicServer.class);
    private final CommandDispatcher<CommandContext> dispatcher =
            new CommandDispatcher<CommandContext>()
                    .register(new ChatHandler(), "CHAT")
                    .register(
                            new PlaybackHandler(),
                            "PLAY_ITEM",
                            "NEXT",
                            "PREVIOUS",
                            "PLAY",
                            "PAUSE",
                            "SEEK")
                    .register(
                            new PlaylistHandler(),
                            "ADD_SONG",
                            "REMOVE_ITEM",
                            "MOVE_ITEM",
                            "REORDER_ITEM")
                    .register(new RankingHandler(), "RANKINGS", "HOME", "HOME_LEAVE");
    private boolean ownsStore;
    private syncmusic.auth.EmailService emailService;

    void configureEmail(syncmusic.auth.EmailService.Mailer mail, byte[] key) {
        if (!(store instanceof JdbcMusicStore jdbc)) return;
        if (emailService != null) emailService.close();
        emailService =
                new syncmusic.auth.EmailService(
                        jdbc.userAccounts(),
                        mail,
                        key,
                        System::currentTimeMillis,
                        this::revokeIdentity);
    }

    private void revokeIdentity(long user) {
        commands.execute(() -> {
            for (Peer peer : List.copyOf(peers))
                if (peer.user != null && peer.user.id() == user) peer.close();
        });
    }

    private void configureEmailEnvironment() {
        try {
            var mail = new syncmusic.auth.SmtpMail(System.getenv());
            String key = System.getenv("SYNCMUSIC_EMAIL_HMAC_KEY");
            if (mail.configured() && key != null)
                configureEmail(mail, Base64.getDecoder().decode(key));
        } catch (IllegalArgumentException ignored) {
            LOG.warn("Email verification configuration is unavailable");
        }
    }

    private final syncmusic.infrastructure.monitoring.ServerMetrics metrics =
            new syncmusic.infrastructure.monitoring.ServerMetrics();

    public syncmusic.infrastructure.monitoring.ServerMetrics metrics() {
        return metrics;
    }

    private final ServerSocket listener;
    private final MusicStore store;
    private final FileTransferServer files;
    private final Map<String, Long> sessions = new ConcurrentHashMap<>();
    private final RoomRepository roomStore;
    private long joinSequence;
    private volatile List<RankingItem> rankings;
    private final ThreadPoolExecutor commands =
            new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(512));
    private final ThreadPoolExecutor roomWorkers =
            new ThreadPoolExecutor(8, 8, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(512));
    private final Map<String, ListeningRoom> rooms = new ConcurrentHashMap<>();
    private final Set<Peer> peers = ConcurrentHashMap.newKeySet();
    private final ExecutorService io =
            new ThreadPoolExecutor(0, 256, 60, TimeUnit.SECONDS, new SynchronousQueue<>());
    private final syncmusic.infrastructure.security.RequestLimits limits =
            new syncmusic.infrastructure.security.RequestLimits();
    private final ExecutorService onlineIo =
            new ThreadPoolExecutor(2, 2, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(16));
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor();
    private volatile boolean closed;

    public MusicServer(String host, int port) throws IOException {
        this(
                host,
                port,
                configuredStore(),
                Integer.parseInt(
                        System.getenv()
                                .getOrDefault(
                                        "SYNCMUSIC_FILE_PORT",
                                        Integer.toString(
                                                port == 0 ? 0 : port == 65535 ? 65534 : port + 1))),
                true);
    }

    private static MusicStore configuredStore() throws IOException {
        DBConnection db = DBConnection.fromEnvironment();
        try {
            syncmusic.infrastructure.database.Migrations.validate(db);
            return new JdbcMusicStore(db);
        } catch (SQLException | RuntimeException e) {
            db.close();
            throw new IOException("DB 마이그레이션 상태를 확인하세요: " + e.getMessage(), e);
        }
    }

    public MusicServer(String host, int port, MusicStore store) throws IOException {
        this(host, port, store, 0);
    }

    public MusicServer(String host, int port, MusicStore store, int filePort) throws IOException {
        this(host, port, store, filePort, false);
    }

    private MusicServer(String host, int port, MusicStore store, int filePort, boolean ownsStore)
            throws IOException {
        this.ownsStore = ownsStore;
        this.store = store;
        this.roomStore = store.rooms();
        metrics.registry.gauge("syncmusic.command.queue", commands, q -> q.getQueue().size());
        configureEmailEnvironment();
        metrics.registry.gauge("syncmusic.connections", this, MusicServer::connectionCount);
        try {
            if (ownsStore && store instanceof JdbcMusicStore jdbc)
                jdbc.bindMetrics(metrics.registry);
            for (RoomRecord record : roomStore.all()) {
                ListeningRoom room = new ListeningRoom(record);
                room.playlist = roomStore.playlist(record.id());
                room.queue.reconcile(room.playlist.stream().map(PlaylistItem::id).toList());
                if (record.ownerId() != null) room.ownerDeadline = Message.now() + 30_000;
                rooms.put(room.id, room);
            }
            rankings = store.rankings();
        } catch (SQLException e) {
            if (ownsStore) store.close();
            metrics.close();
            throw new IOException(
                    "MySQL 연결/테이블 확인 실패 (SQLState "
                            + e.getSQLState()
                            + "). schema.sql과 DB 설정을 확인하세요.",
                    e);
        }
        try {
            listener = syncmusic.network.Transport.listen(host, port);
        } catch (IOException e) {
            if (ownsStore) store.close();
            metrics.close();
            throw e;
        }
        try {
            files =
                    store.accountsEnabled()
                            ? new FileTransferServer(host, filePort, store, sessions::get, limits)
                            : null;
            if (files != null) files.bindMetrics(metrics.registry);
        } catch (IOException e) {
            listener.close();
            if (ownsStore) store.close();
            metrics.close();
            throw e;
        }
        io.execute(this::accept);
        timer.scheduleAtFixedRate(this::tick, 200, 200, TimeUnit.MILLISECONDS);
    }

    public int port() {
        return listener.getLocalPort();
    }

    private synchronized int connectionCount() {
        return peers.size();
    }

    public int filePort() {
        return files == null ? 0 : files.port();
    }

    private void accept() {
        while (!closed) {
            try {
                Socket socket = listener.accept();
                socket.setTcpNoDelay(true);
                socket.setSoTimeout(15_000);
                synchronized (this) {
                    if (closed
                            || peers.size() >= 100
                            || peers.stream()
                                            .filter(p ->
                                                    p.name == null
                                                            && p.socket
                                                                    .getInetAddress()
                                                                    .equals(
                                                                            socket
                                                                                    .getInetAddress()))
                                            .count()
                                    >= 5) {
                        socket.close();
                        continue;
                    }
                    Peer peer = new Peer(socket);
                    peers.add(peer);
                    io.execute(peer::writeLoop);
                    io.execute(peer::readLoop);
                }
            } catch (IOException e) {
                if (!closed) LOG.warn("Connection accept failed", e);
            }
        }
    }

    private void tick() {
        if (closed) return;
        for (Peer p : List.copyOf(peers)) {
            long now = System.currentTimeMillis();
            if (p.sessionExpiresAt > 0 && now >= p.sessionExpiresAt
                    || p.name == null && now - p.connectedAt > 15000
                    || p.writingSince > 0 && now - p.writingSince > 15000) p.close();
        }
        for (ListeningRoom room : List.copyOf(rooms.values()))
            if (room.tickQueued.compareAndSet(false, true))
                try {
                    room.mailbox.execute(() -> {
                        try {
                            synchronized (room) {
                                if (closed || !rooms.containsKey(room.id)) return;
                                if (room.ownerDeadline > 0 && Message.now() >= room.ownerDeadline)
                                    try {
                                        transferToEarliest(room);
                                    } catch (SQLException e) {
                                        broadcast(room, dbError(e));
                                    }
                                broadcastState(room);
                            }
                        } finally {
                            room.tickQueued.set(false);
                        }
                    });
                } catch (RejectedExecutionException e) {
                    room.tickQueued.set(false);
                }
    }

    private List<String> names() {
        return peers.stream().filter(p -> p.name != null).map(p -> p.name).toList();
    }

    private List<String> members(ListeningRoom room) {
        return peers.stream().filter(p -> p.room == room).map(p -> p.name).toList();
    }

    private Message catalog() {
        return Message.roomList(rooms.values().stream().map(this::roomInfo).toList());
    }

    private RoomInfo roomInfo(ListeningRoom r) {
        return new RoomInfo(
                r.id,
                r.name,
                members(r).size(),
                r.record.ownerId(),
                r.record.ownerName(),
                r.record.everyoneControls(),
                r.record.shuffle(),
                r.record.repeatMode(),
                r.record.revision(),
                peers.stream()
                        .filter(p -> p.room == r && p.user != null)
                        .sorted(Comparator.comparingLong(p -> p.joinedAt))
                        .map(p -> new RoomMember(p.user.id(), p.name))
                        .toList(),
                r.playlist.stream()
                        .filter(i -> i.id() == r.currentItemId)
                        .map(i -> i.song().title())
                        .findFirst()
                        .orElse(null));
    }

    private void broadcastCatalog() {
        Message message = catalog();
        for (Peer p : List.copyOf(peers)) if (p.name != null) p.offer(message);
        broadcastAll(Message.online(names().size()));
    }

    private void broadcastAll(Message message) {
        for (Peer p : List.copyOf(peers)) if (p.name != null) p.offer(message);
    }

    private static Message dbError(SQLException e) {
        LOG.warn("Database request failed (SQLState {})", e.getSQLState());
        return Message.notice("ERROR", "DATABASE_UNAVAILABLE", "DB 작업 실패. 잠시 후 다시 시도하세요.");
    }

    private Song available(long id) throws SQLException {
        Song song = store.song(id);
        if (!song.available()) throw new IllegalArgumentException("음악 파일을 먼저 등록해 주세요.");
        return song;
    }

    private void favoriteSnapshot(Peer p, String request) throws SQLException {
        if (p.user == null) throw new IllegalArgumentException("로그인 후 사용할 수 있습니다.");
        try {
            p.offer(
                    Message.notice(
                                    "FAVORITES",
                                    null,
                                    new com.fasterxml.jackson.databind.ObjectMapper()
                                            .writeValueAsString(store.favorites(p.user.id())))
                            .correlated(request));
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new SQLException("Favorite response encoding", e);
        }
    }

    private void personalChanged(Peer p, long id) throws SQLException {
        p.offer(Message.collections(store.collections(p.user.id())).collection(id));
        p.offer(Message.personalItems(id, store.personal(p.user.id(), id)));
        favoriteSnapshot(p, null);
    }

    private int indexOf(ListeningRoom room, long id) {
        for (int i = 0; i < room.playlist.size(); i++)
            if (room.playlist.get(i).id() == id) return i;
        return -1;
    }

    private PlaylistItem item(ListeningRoom room, long id) {
        int index = indexOf(room, id);
        if (index < 0) throw new IllegalArgumentException("재생목록에서 곡을 선택하세요.");
        return room.playlist.get(index);
    }

    private void refreshRankings() {
        try {
            rankings = store.rankings();
            for (Peer p : List.copyOf(peers))
                if (p.name != null) {
                    p.offer(Message.chart(p.chartPeriod, store.rankings(p.chartPeriod)));
                    if (p.user != null && p.homeSubscribed) sendHome(p);
                }
        } catch (SQLException e) {
            broadcastAll(dbError(e));
        }
    }

    private void sendHome(Peer p) throws SQLException {
        p.offer(
                Message.home(
                        store.recent(p.user.id()),
                        store.rankings(ChartPeriod.DAY).stream().limit(5).toList()));
    }

    private void select(ListeningRoom room, PlaylistItem item, boolean playNow)
            throws SQLException {
        select(room, item, playNow, UUID.randomUUID().toString());
    }

    private void select(ListeningRoom room, PlaylistItem item, boolean playNow, String token)
            throws SQLException {
        room.queue.select(item.id());
        if (playNow && room.currentItemId == item.id()) {
            playCurrent(room);
            return;
        }
        if (token == null) token = UUID.randomUUID().toString();
        if (store.accountsEnabled()) {
            if (!item.song().available())
                throw new IllegalArgumentException("음악 파일을 먼저 다시 등록해 주세요.");
            room.currentItemId = item.id();
            broadcastCatalog();
            room.playToken = token;
            room.counted = false;
            room.startAt = 0;
            Song song = item.song();
            room.state.apply(
                    Message.track(song.fileHash(), song.title(), song.durationMs()), Message.now());
            if (playNow) prepare(room);
            return;
        }
        if (playNow) store.recordShared(item.song().id(), token, room.id); // DB 성공 뒤 재생 상태를 확정합니다.
        room.currentItemId = item.id();
        broadcastCatalog();
        room.playToken = token;
        room.counted = playNow;
        Song song = item.song();
        room.state.apply(
                Message.track(song.fileHash(), song.title(), song.durationMs()), Message.now());
        if (playNow) {
            room.state.apply(Message.command("PLAY"), Message.now());
            refreshRankings();
        }
    }

    private void playCurrent(ListeningRoom room) throws SQLException {
        if (room.pending) return;
        PlaylistItem item = item(room, room.currentItemId);
        Message before = room.state.snapshot(Message.now(), List.of());
        if (before.playing()) return;
        if (before.position() >= before.duration() && room.counted) {
            room.playToken = UUID.randomUUID().toString();
            room.counted = false;
        }
        if (store.accountsEnabled() && !room.counted) {
            prepare(room);
            return;
        }
        if (!room.counted) {
            store.recordShared(item.song().id(), room.playToken, room.id);
            room.counted = true;
            refreshRankings();
        }
        room.startAt = store.accountsEnabled() ? Message.now() + 400 : 0;
        room.state.apply(Message.command("PLAY"), room.startAt == 0 ? Message.now() : room.startAt);
    }

    private void prepare(ListeningRoom room) {
        room.pending = true;
        room.deadline = Message.now() + 60_000;
        room.startAt = 0;
        room.ready.clear();
        room.expected.clear();
        peers.stream().filter(p -> p.room == room).forEach(room.expected::add);
    }

    private void startPrepared(ListeningRoom room) throws SQLException {
        if (!room.pending) return;
        boolean timeout = Message.now() >= room.deadline;
        if (!room.ready.containsAll(room.expected) && !timeout) return;
        if (room.ready.isEmpty()) {
            if (timeout) {
                room.pending = false;
                broadcast(room, Message.notice("ERROR", null, "음악 파일 준비 시간이 초과됐어요. 다시 재생하세요."));
            }
            return;
        }
        store.recordShared(item(room, room.currentItemId).song().id(), room.playToken, room.id);
        room.counted = true;
        room.pending = false;
        room.startAt = Message.now() + 500;
        room.state.apply(Message.command("PLAY"), room.startAt);
        refreshRankings();
        if (timeout)
            broadcast(
                    room,
                    Message.notice("SYSTEM", null, "준비된 사용자부터 재생합니다. 나머지 사용자는 다운로드 후 합류합니다."));
    }

    private void changedPlaylist(ListeningRoom room, List<PlaylistItem> updated) {
        room.playlist = updated;
        room.queue.reconcile(updated.stream().map(PlaylistItem::id).toList());
        if (room.currentItemId != 0 && indexOf(room, room.currentItemId) < 0) {
            room.currentItemId = 0;
            room.pending = false;
            room.state.clear(Message.now());
        }
        broadcast(room, playlistMessage(room));
        broadcastState(room);
    }

    private Message playlistMessage(ListeningRoom room) {
        try {
            var names = roomStore.contributors(room.id);
            return Message.playlist(
                    room.playlist,
                    room.playlist.stream().map(i -> names.getOrDefault(i.id(), "정보 없음")).toList());
        } catch (SQLException e) {
            LOG.warn("Playlist contributor lookup failed: {}", e.getSQLState());
            return Message.playlist(room.playlist);
        }
    }

    private void broadcast(ListeningRoom room, Message m) {
        for (Peer p : List.copyOf(peers))
            if (p.room == room) p.offer(m.withRoom(room.id, room.name));
    }

    private void broadcastState(ListeningRoom room) {
        try {
            startPrepared(room);
        } catch (SQLException e) {
            room.pending = false;
            broadcast(room, dbError(e));
        }
        if (room.state.ended(Message.now())) {
            long next = room.queue.next(true);
            if (next != 0)
                try {
                    // A completed cycle always creates a new server-owned playback session.
                    room.currentItemId = 0;
                    select(room, item(room, next), true);
                } catch (SQLException e) {
                    room.state.apply(Message.command("PAUSE"), Message.now());
                    broadcast(room, dbError(e));
                }
        }
        broadcast(
                room,
                room.state
                        .snapshot(Message.now(), members(room))
                        .session(room.playToken, room.pending, room.startAt));
    }

    private void requireRoom(Peer p, Message m) {
        if (p.room == null) throw new IllegalArgumentException("먼저 방을 만들거나 입장하세요.");
        if (!p.room.id.equals(m.roomId()))
            throw new IllegalArgumentException("현재 참여한 방의 명령만 보낼 수 있습니다.");
    }

    private boolean isHost(Peer p) {
        return !store.accountsEnabled()
                || p.user != null && Objects.equals(p.room.record.ownerId(), p.user.id());
    }

    private boolean canControl(Peer p) {
        return isHost(p) || p.room.record.everyoneControls();
    }

    private void requireControl(Peer p, Message m) {
        requireRoom(p, m);
        if (!canControl(p)) throw new IllegalArgumentException("방장만 재생과 목록 순서를 변경할 수 있어요.");
    }

    private void requireHost(Peer p, Message m) {
        requireRoom(p, m);
        if (!isHost(p)) throw new IllegalArgumentException("방장만 사용할 수 있는 기능입니다.");
    }

    private void changeOwner(ListeningRoom room, Peer next) throws SQLException {
        RoomRecord r = room.record;
        room.record =
                roomStore.save(
                        new RoomRecord(
                                r.id(),
                                r.name(),
                                next == null || next.user == null ? null : next.user.id(),
                                next == null ? null : next.name,
                                r.everyoneControls(),
                                r.shuffle(),
                                r.repeatMode(),
                                r.revision()));
        room.ownerDeadline = 0;
        broadcast(
                room,
                Message.notice(
                        "SYSTEM", null, next == null ? "방장이 퇴장했습니다." : next.name + " 님이 새 방장입니다."));
        broadcastCatalog();
    }

    private void transferToEarliest(ListeningRoom room) throws SQLException {
        changeOwner(
                room,
                peers.stream()
                        .filter(p -> p.room == room)
                        .min(Comparator.comparingLong(p -> p.joinedAt))
                        .orElse(null));
    }

    private void leave(Peer p, boolean unexpected) throws SQLException {
        ListeningRoom previous = p.room;
        if (previous != null)
            synchronized (previous) {
                leaveLocked(p, unexpected);
            }
    }

    private void leaveLocked(Peer p, boolean unexpected) throws SQLException {
        ListeningRoom previous = p.room;
        if (previous == null) return;
        if (!unexpected && p.user != null) store.sessions().room(p.user.id(), null);
        boolean owner =
                isHost(p)
                        && (p.user == null
                                || peers.stream()
                                        .noneMatch(other ->
                                                other != p
                                                        && other.room == previous
                                                        && other.user != null
                                                        && other.user.id() == p.user.id()));
        p.room = null;
        previous.expected.remove(p);
        previous.ready.remove(p);
        if (owner) {
            if (unexpected && p.user != null) previous.ownerDeadline = Message.now() + 30_000;
            else transferToEarliest(previous);
        }
        if (members(previous).isEmpty()) {
            previous.pending = false;
            previous.startAt = 0;
            if (previous.currentItemId != 0)
                previous.state.apply(Message.command("PAUSE"), Message.now());
        } else broadcast(previous, Message.notice("SYSTEM", null, p.name + " 님이 나갔습니다."));
        broadcastState(previous);
    }

    private void enter(Peer p, ListeningRoom room) throws SQLException {
        synchronized (room) {
            if (rooms.get(room.id) != room) throw new IllegalArgumentException("삭제된 음악방입니다.");
            enterLocked(p, room);
        }
    }

    private void enterLocked(Peer p, ListeningRoom room) throws SQLException {
        if (p.room != room) {
            leave(p, false);
            p.room = room;
            if (p.user != null) store.sessions().room(p.user.id(), room.id);
            p.joinedAt = ++joinSequence;
            if (room.record.ownerId() == null && p.user != null) changeOwner(room, p);
            if (isHost(p)) room.ownerDeadline = 0;
            if (room.pending) room.expected.add(p);
            p.offer(Message.command("ROOM_JOINED").withRoom(room.id, room.name));
            p.offer(playlistMessage(room).withRoom(room.id, room.name));
            broadcast(room, Message.notice("SYSTEM", null, p.name + " 님이 입장했습니다."));
        }
        broadcastState(room);
        broadcastCatalog();
    }

    private void receive(Peer p, Message m) {
        if (!peers.contains(p)) return;
        long started = System.nanoTime();
        boolean failed = false;
        try (var requestContext =
                        org.slf4j.MDC.putCloseable(
                                "requestId", Objects.toString(m.requestId(), ""));
                var roomContext =
                        org.slf4j.MDC.putCloseable("roomId", Objects.toString(m.roomId(), ""))) {
            try {
                if (m.type().equals("AUTH_PROBE")) {
                    limits.check("probe:" + p.socket.getInetAddress().getHostAddress(), 20, 60000);
                    p.offer(Message.notice("SERVER_READY", null, "서버 연결 가능"));
                    return;
                }
                if (m.type().equals("EMAIL")) {
                    String ip = p.socket.getInetAddress().getHostAddress();
                    limits.check("email:" + ip, 30, 60000);
                    if (emailService == null) {
                        p.offer(
                                Message.notice(
                                                "EMAIL_RESULT",
                                                null,
                                                "{\"ok\":false,\"message\":\"서버 이메일 설정이 필요합니다."
                                                    + " 관리자에게 문의하세요.\"}")
                                        .correlated(m.requestId()));
                        return;
                    }
                    final syncmusic.model.EmailAction action;
                    try {
                        action =
                                new com.fasterxml.jackson.databind.ObjectMapper()
                                        .readValue(m.text(), syncmusic.model.EmailAction.class);
                    } catch (Exception e) {
                        throw new IllegalArgumentException("요청을 확인하세요.");
                    }
                    if ("REQUEST".equals(action.action()))
                        limits.check("email-send:" + ip, 10, 3600000);
                    onlineIo.execute(() -> {
                        syncmusic.model.EmailResult result;
                        try {
                            result = emailService.handle(action, p.user);
                        } catch (Exception e) {
                            result =
                                    new syncmusic.model.EmailResult(
                                            false, "요청을 확인하거나 잠시 후 다시 시도하세요.", null, null, 0, 0);
                        }
                        try {
                            p.offer(
                                    Message.notice(
                                                    "EMAIL_RESULT",
                                                    null,
                                                    new com.fasterxml.jackson.databind
                                                                    .ObjectMapper()
                                                            .writeValueAsString(result))
                                            .correlated(m.requestId()));
                        } catch (Exception ignored) {
                        }
                    });
                    return;
                }
                if (m.type().equals("REGISTER") && store.accountsEnabled())
                    throw new IllegalArgumentException("이메일 인증 후 회원가입을 진행하세요.");
                if (p.name == null) {
                    if (store.accountsEnabled()) {
                        String ip = p.socket.getInetAddress().getHostAddress();
                        if (m.type().equals("REGISTER")) limits.check("register:" + ip, 5, 600000);
                        if (m.type().equals("LOGIN")
                                && limits.loginBlocked(ip, Objects.toString(m.name(), "")))
                            throw new syncmusic.infrastructure.security.RequestLimits
                                    .LimitExceeded();
                        if (!m.type().equals("LOGIN")
                                && !m.type().equals("REGISTER")
                                && !m.type().equals("RESUME"))
                            throw new IllegalArgumentException("이 버전은 계정 로그인이 필요합니다.");
                        syncmusic.repository.SessionRepository.Restored restored = null;
                        if (m.type().equals("RESUME")) {
                            limits.check("resume:" + ip, 20, 60000);
                            restored =
                                    store.sessions()
                                            .rotate(
                                                    m.resumeSession() == null
                                                            ? null
                                                            : m.resumeSession().token());
                        }
                        UserInfo user =
                                restored != null
                                        ? restored.user()
                                        : m.type().equals("REGISTER")
                                                ? store.register(m.name(), m.password(), m.text())
                                                : store.login(m.name(), m.password());
                        if (restored != null)
                            for (Peer old : List.copyOf(peers))
                                if (old != p && old.user != null && old.user.id() == user.id())
                                    old.close();
                        if (peers.stream()
                                .anyMatch(peer -> peer.user != null && peer.user.id() == user.id()))
                            throw new IllegalArgumentException("이미 접속 중인 계정입니다.");
                        p.user = user;
                        ResumeSession resume =
                                restored == null
                                        ? store.sessions().issue(user.id())
                                        : restored.session();
                        p.sessionExpiresAt = resume.expiresAt();
                        p.name = user.nickname();
                        p.token = UUID.randomUUID().toString();
                        sessions.put(p.token, user.id());
                        p.offer(
                                Message.notice("WELCOME", p.name, "로그인되었습니다.")
                                        .account(user, p.token, filePort())
                                        .withResume(resume));
                        p.offer(Message.playlist(List.of()));
                        p.offer(Message.rankings(rankings));
                        p.offer(Message.collections(store.collections(user.id())));
                        broadcastCatalog();
                        if (resume.roomId() != null && rooms.containsKey(resume.roomId()))
                            enter(p, rooms.get(resume.roomId()));
                        return;
                    }
                    if (!m.type().equals("HELLO")
                            || m.name() == null
                            || !m.name().matches("[^\\p{Cntrl}]{1,24}")
                            || m.name().isBlank())
                        throw new IllegalArgumentException("닉네임은 1~24자로 입력하세요.");
                    String name = m.name().strip();
                    if (names().contains(name))
                        throw new IllegalArgumentException("이미 사용 중인 닉네임입니다.");
                    p.name = name;
                    p.offer(Message.notice("WELCOME", name, "방을 선택하거나 새 방을 만들어 보세요."));
                    p.offer(Message.playlist(List.of()));
                    p.offer(Message.rankings(rankings));
                    broadcastCatalog();
                    return;
                }
                if (m.requestId() != null && p.completed.contains(m.requestId())) return;
                if (m.requestId() != null && !m.requestId().matches("[a-f0-9-]{36}"))
                    throw new IllegalArgumentException("요청 ID가 올바르지 않습니다.");
                String identity = p.user == null ? "legacy:" + p.name : "user:" + p.user.id();
                if (!Set.of("READY", "PING").contains(m.type()))
                    limits.check("command:" + identity, 20, 1000);
                if (m.type().equals("READY")) limits.check("ready:" + identity, 20, 1000);
                if (m.type().equals("ACCOUNT_PASSWORD"))
                    limits.check("password:" + identity, 3, 60000);
                if (m.type().equals("ACCOUNT_NICKNAME"))
                    limits.check("profile:" + identity, 5, 60000);
                if (m.type().equals("INVITE_USER")) limits.check("invite:" + identity, 5, 60000);
                if (m.type().equals("CHAT")) limits.check("chat:" + identity, 10, 10000);
                if (m.type().equals("CREATE_ROOM")) limits.check("room:" + identity, 3, 60000);
                if (Set.of("IMPORT_ONLINE", "SEARCH_ONLINE").contains(m.type()))
                    limits.check("online:" + identity, 30, 60000);
                if (!dispatcher.dispatch(new SessionContext(p), m))
                    switch (m.type()) {
                        case "SEARCH_ONLINE" -> {
                            if (p.user == null)
                                throw new IllegalArgumentException("로그인 후 검색할 수 있습니다.");
                            String query = Objects.toString(m.text(), "").strip();
                            if (query.isEmpty()
                                    || query.length() > 120
                                    || query.chars().anyMatch(Character::isISOControl))
                                throw new IllegalArgumentException("검색어는 1~120자로 입력하세요.");
                            if (p.searchBusy)
                                throw new IllegalArgumentException("이전 검색이 끝난 뒤 다시 검색하세요.");
                            p.searchBusy = true;
                            try {
                                onlineIo.execute(() -> {
                                    try {
                                        p.offer(
                                                Message.searchResults(
                                                        m.requestId(),
                                                        new AudiusClient().search(query)));
                                    } catch (Exception e) {
                                        LOG.warn(
                                                "Online search unavailable: {}",
                                                e.getClass().getSimpleName());
                                        p.offer(
                                                Message.notice(
                                                                "ERROR",
                                                                "ONLINE_UNAVAILABLE",
                                                                "음악 검색 서비스에 연결할 수 없습니다. 잠시 후 다시"
                                                                        + " 시도하세요.")
                                                        .correlated(m.requestId()));
                                    } finally {
                                        p.searchBusy = false;
                                    }
                                });
                            } catch (RejectedExecutionException e) {
                                p.searchBusy = false;
                                throw new IllegalArgumentException("검색 요청이 많습니다. 잠시 후 다시 시도하세요.");
                            }
                        }
                        case "IMPORT_ONLINE" -> {
                            if (p.user == null)
                                throw new IllegalArgumentException("로그인 후 사용할 수 있습니다.");
                            if (!List.of("play", "save", "share", "favorite").contains(m.text()))
                                throw new IllegalArgumentException("인터넷 음악 동작이 올바르지 않습니다.");
                            if (p.onlineBusy)
                                throw new IllegalArgumentException("이전 인터넷 음악 요청을 처리 중입니다.");
                            p.onlineBusy = true;
                            try {
                                onlineIo.execute(() -> {
                                    Song song = null;
                                    String error = null;
                                    try {
                                        song = new AudiusClient().track(m.name());
                                    } catch (Exception e) {
                                        error = e.getMessage();
                                    }
                                    Song loaded = song;
                                    String failure = error;
                                    try {
                                        commands.execute(() -> finishOnline(p, m, loaded, failure));
                                    } catch (RejectedExecutionException ignored) {
                                    }
                                });
                            } catch (RejectedExecutionException e) {
                                p.onlineBusy = false;
                                throw new IllegalArgumentException(
                                        "인터넷 음악 요청이 많습니다. 잠시 후 다시 시도하세요.");
                            }
                        }
                        case "PING" ->
                                p.offer(
                                        new Message(
                                                "PONG",
                                                null,
                                                null,
                                                null,
                                                0,
                                                0,
                                                false,
                                                0,
                                                Message.now(),
                                                m.clientTime(),
                                                null,
                                                null));
                        case "LIST_ROOMS" -> p.offer(catalog());
                        case "LIST_PLAYLIST" -> {
                            requireRoom(p, m);
                            p.offer(playlistMessage(p.room).inRoom(p.room.id));
                        }
                        case "ACCOUNT_NICKNAME", "ACCOUNT_PASSWORD" -> {
                            if (p.user == null)
                                throw new IllegalArgumentException("로그인 후 사용할 수 있습니다.");
                            ResumeSession renewed = null;
                            if (m.type().equals("ACCOUNT_NICKNAME"))
                                p.user = store.updateNickname(p.user.id(), m.text());
                            else {
                                java.util.Map<?, ?> data;
                                try {
                                    data =
                                            new com.fasterxml.jackson.databind.ObjectMapper()
                                                    .readValue(m.text(), java.util.Map.class);
                                } catch (Exception e) {
                                    throw new IllegalArgumentException("비밀번호 입력을 확인하세요.");
                                }
                                p.user =
                                        store.updatePassword(
                                                p.user.id(),
                                                Objects.toString(data.get("current"), ""),
                                                Objects.toString(data.get("next"), ""));
                                renewed = store.sessions().issue(p.user.id());
                                p.sessionExpiresAt = renewed.expiresAt();
                                if (p.room != null) store.sessions().room(p.user.id(), p.room.id);
                            }
                            p.name = p.user.nickname();
                            p.offer(
                                    Message.notice("ACCOUNT_UPDATED", null, "계정 정보를 변경했습니다.")
                                            .account(p.user, p.token, filePort())
                                            .withResume(renewed)
                                            .correlated(m.requestId()));
                            for (var record : store.rooms().all()) {
                                var room = rooms.get(record.id());
                                if (room != null) room.record = record;
                            }
                            broadcastCatalog();
                            if (p.room != null)
                                broadcast(
                                        p.room,
                                        p.room.state
                                                .snapshot(Message.now(), members(p.room))
                                                .session(
                                                        p.room.playToken,
                                                        p.room.pending,
                                                        p.room.startAt));
                        }
                        case "INVITE_USER" -> {
                            requireRoom(p, m);
                            if (p.user == null)
                                throw new IllegalArgumentException("로그인 후 사용할 수 있습니다.");
                            Peer target =
                                    peers.stream()
                                            .filter(v ->
                                                    v.user != null
                                                            && v.user.username().equals(m.name()))
                                            .findFirst()
                                            .orElseThrow(() ->
                                                    new IllegalArgumentException(
                                                            "접속 중인 사용자를 찾을 수 없습니다."));
                            if (target == p) throw new IllegalArgumentException("다른 사용자를 선택하세요.");
                            target.offer(
                                    Message.notice("ROOM_INVITE", p.name, p.room.record.name())
                                            .inRoom(p.room.id));
                            p.offer(Message.notice("SYSTEM", null, "초대를 보냈습니다.").inRoom(p.room.id));
                        }
                        case "FAVORITES" -> favoriteSnapshot(p, m.requestId());
                        case "FAVORITE", "SET_FAVORITE" -> {
                            if (p.user == null)
                                throw new IllegalArgumentException("로그인 후 사용할 수 있습니다.");
                            if (m.type().equals("SET_FAVORITE")
                                    && !List.of("true", "false").contains(m.text()))
                                throw new IllegalArgumentException("좋아요 상태가 올바르지 않습니다.");
                            store.setFavorite(
                                    p.user.id(),
                                    m.type().equals("SET_FAVORITE")
                                            ? Long.parseLong(m.name())
                                            : m.itemId(),
                                    m.type().equals("FAVORITE") || Boolean.parseBoolean(m.text()));
                            favoriteSnapshot(p, m.requestId());
                            if (m.type().equals("FAVORITE"))
                                p.offer(Message.notice("SYSTEM", null, "좋아하는 곡에 저장했습니다."));
                            p.offer(Message.collections(store.collections(p.user.id())));
                        }
                        case "COLLECTIONS" ->
                                p.offer(Message.collections(store.collections(p.user.id())));
                        case "CREATE_COLLECTION" -> {
                            long id = store.createCollection(p.user.id(), m.text());
                            personalChanged(p, id);
                        }
                        case "RENAME_COLLECTION" -> {
                            store.renameCollection(p.user.id(), m.playlistId(), m.text());
                            personalChanged(p, m.playlistId());
                        }
                        case "DELETE_COLLECTION" -> {
                            store.deleteCollection(p.user.id(), m.playlistId());
                            favoriteSnapshot(p, null);
                            p.offer(Message.collections(store.collections(p.user.id())));
                        }
                        case "PERSONAL_ITEMS" ->
                                p.offer(
                                        Message.personalItems(
                                                m.playlistId(),
                                                store.personal(p.user.id(), m.playlistId())));
                        case "ADD_PERSONAL" -> {
                            store.addPersonal(p.user.id(), m.playlistId(), List.of(m.itemId()));
                            personalChanged(p, m.playlistId());
                        }
                        case "REMOVE_PERSONAL" -> {
                            store.removePersonal(p.user.id(), m.playlistId(), m.itemId());
                            personalChanged(p, m.playlistId());
                        }
                        case "REORDER_PERSONAL" -> {
                            store.reorderPersonal(
                                    p.user.id(), m.playlistId(), m.itemId(), m.position());
                            personalChanged(p, m.playlistId());
                        }
                        case "SAVE_SHARED" -> {
                            if (m.itemId() == 0) requireRoom(p, m);
                            else available(m.itemId());
                            long id =
                                    m.playlistId() == 0
                                            ? store.createCollection(p.user.id(), m.text())
                                            : m.playlistId();
                            List<Long> songs =
                                    m.itemId() == 0
                                            ? p.room.playlist.stream()
                                                    .map(i -> i.song().id())
                                                    .toList()
                                            : List.of(m.itemId());
                            store.addPersonal(p.user.id(), id, songs);
                            personalChanged(p, id);
                        }
                        case "SHARE_SONG", "SHARE_COLLECTION" -> {
                            requireRoom(p, m);
                            List<Song> songs =
                                    m.type().equals("SHARE_SONG")
                                            ? List.of(available(m.itemId()))
                                            : store.personal(p.user.id(), m.playlistId()).stream()
                                                    .map(PlaylistItem::song)
                                                    .toList();
                            if (songs.isEmpty())
                                throw new IllegalArgumentException("플레이리스트가 비어 있습니다.");
                            for (Song song : songs) available(song.id());
                            changedPlaylist(p.room, roomStore.add(p.room.id, songs, p.user.id()));
                            if (canControl(p))
                                select(
                                        p.room,
                                        p.room.playlist.stream()
                                                .filter(i -> i.song().id() == songs.get(0).id())
                                                .findFirst()
                                                .orElseThrow(),
                                        true);
                            broadcastState(p.room);
                        }
                        case "PERSONAL_PLAY" -> {
                            Song song = available(m.itemId());
                            p.personalSong = song.id();
                            p.personalToken = UUID.randomUUID().toString();
                            p.offer(Message.personalSession(song, p.personalToken));
                        }
                        case "PERSONAL_STARTED" -> {
                            if (p.personalToken == null
                                    || !p.personalToken.equals(m.playbackSessionId()))
                                throw new IllegalArgumentException("개인 재생 세션이 만료됐습니다.");
                            store.recordPersonal(p.user.id(), p.personalSong, p.personalToken);
                            refreshRankings();
                        }
                        case "READY" -> {
                            requireRoom(p, m);
                            if (p.room.pending
                                    && Objects.equals(m.playbackSessionId(), p.room.playToken)) {
                                p.room.ready.add(p);
                                broadcastState(p.room);
                            }
                        }
                        case "SYNC" -> {
                            requireRoom(p, m);
                            broadcastState(p.room);
                        }
                        case "TRACK" -> {
                            requireControl(p, m);
                            if (store.accountsEnabled())
                                throw new IllegalArgumentException("공유 목록에서 음악을 선택하세요.");
                            // 기존 보관함에서 보낸 TRACK은 먼저 등록된 SHA-256 곡을 사용합니다.
                            // 제목에 '/'가 있어도 실제 파일명과 혼동하지 않습니다.
                            if (p.room.playlist.stream()
                                    .noneMatch(v -> v.song().fileHash().equals(m.track()))) {
                                Song metadata =
                                        new Song(
                                                0,
                                                m.title(),
                                                null,
                                                m.title(),
                                                m.track(),
                                                m.duration());
                                Song saved =
                                        store.add(metadata).stream()
                                                .map(PlaylistItem::song)
                                                .filter(v ->
                                                        v.fileHash().equals(metadata.fileHash()))
                                                .findFirst()
                                                .orElseThrow();
                                changedPlaylist(
                                        p.room, roomStore.add(p.room.id, List.of(saved), null));
                            }
                            PlaylistItem selected =
                                    p.room.playlist.stream()
                                            .filter(v -> v.song().fileHash().equals(m.track()))
                                            .findFirst()
                                            .orElseThrow();
                            select(p.room, selected, false);
                            broadcastState(p.room);
                        }
                        case "CREATE_ROOM" -> {
                            String label = m.roomName();
                            if (label == null
                                    || label.isBlank()
                                    || !label.matches("[^\\p{Cntrl}]{1,40}"))
                                throw new IllegalArgumentException("방 이름은 1~40자로 입력하세요.");
                            if (rooms.size() >= 64)
                                throw new IllegalArgumentException("방을 더 만들 수 없습니다.");
                            String trimmed = label.strip();
                            if (rooms.values().stream().anyMatch(r -> r.name.equals(trimmed)))
                                throw new IllegalArgumentException("이미 사용 중인 방 이름입니다.");
                            ListeningRoom room =
                                    new ListeningRoom(
                                            roomStore.create(
                                                    trimmed, p.user == null ? null : p.user.id()));
                            if (p.user != null)
                                room.record =
                                        new RoomRecord(
                                                room.id,
                                                trimmed,
                                                p.user.id(),
                                                p.name,
                                                false,
                                                false,
                                                "OFF",
                                                0);
                            rooms.put(room.id, room);
                            enter(p, room);
                        }
                        case "JOIN_ROOM" -> {
                            ListeningRoom room = rooms.get(m.roomId());
                            if (room == null)
                                throw new IllegalArgumentException("방이 없어졌습니다. 목록을 새로고침하세요.");
                            enter(p, room);
                        }
                        case "LEAVE_ROOM" -> {
                            requireRoom(p, m);
                            leave(p, false);
                            p.offer(Message.command("ROOM_LEFT"));
                            broadcastCatalog();
                        }
                        case "ROOM_SETTINGS" -> {
                            requireHost(p, m);
                            RoomRecord r = p.room.record;
                            String[] values = Objects.toString(m.text(), "").split(":");
                            if (values.length != 3
                                    || !Set.of("HOST", "ALL").contains(values[0])
                                    || !Set.of("true", "false").contains(values[1]))
                                throw new IllegalArgumentException("방 설정이 올바르지 않습니다.");
                            PlaybackQueue.Repeat repeat = PlaybackQueue.Repeat.valueOf(values[2]);
                            p.room.record =
                                    roomStore.save(
                                            new RoomRecord(
                                                    r.id(),
                                                    r.name(),
                                                    r.ownerId(),
                                                    r.ownerName(),
                                                    values[0].equals("ALL"),
                                                    Boolean.parseBoolean(values[1]),
                                                    repeat.name(),
                                                    r.revision()));
                            p.room.queue.configure(p.room.record.shuffle(), repeat);
                            broadcastCatalog();
                        }
                        case "RENAME_ROOM" -> {
                            requireHost(p, m);
                            String name = m.text();
                            if (name == null
                                    || name.isBlank()
                                    || !name.matches("[^\\p{Cntrl}]{1,40}"))
                                throw new IllegalArgumentException("방 이름은 1~40자로 입력하세요.");
                            RoomRecord r = p.room.record;
                            p.room.record =
                                    roomStore.save(
                                            new RoomRecord(
                                                    r.id(),
                                                    name.strip(),
                                                    r.ownerId(),
                                                    r.ownerName(),
                                                    r.everyoneControls(),
                                                    r.shuffle(),
                                                    r.repeatMode(),
                                                    r.revision()));
                            p.room.name = name.strip();
                            broadcastCatalog();
                        }
                        case "TRANSFER_HOST", "KICK" -> {
                            requireHost(p, m);
                            Peer target =
                                    peers.stream()
                                            .filter(v ->
                                                    v.room == p.room
                                                            && v.user != null
                                                            && v.user.id() == m.itemId())
                                            .findFirst()
                                            .orElseThrow(() ->
                                                    new IllegalArgumentException("현재 참여자를 선택하세요."));
                            if (target == p) throw new IllegalArgumentException("다른 참여자를 선택하세요.");
                            if (m.type().equals("TRANSFER_HOST")) changeOwner(p.room, target);
                            else {
                                leave(target, false);
                                target.offer(Message.command("ROOM_LEFT"));
                                target.offer(Message.notice("SYSTEM", null, "방장에 의해 퇴장했습니다."));
                                broadcastCatalog();
                            }
                        }
                        case "DELETE_ROOM" -> {
                            requireHost(p, m);
                            ListeningRoom removed = p.room;
                            roomStore.delete(removed.id);
                            rooms.remove(removed.id);
                            for (Peer member : peers)
                                if (member.room == removed) {
                                    member.room = null;
                                    member.offer(Message.command("ROOM_LEFT"));
                                }
                            broadcastCatalog();
                        }
                        case "BYE" -> {
                            if (p.user != null) store.sessions().revoke(p.user.id());
                            leave(p, false);
                            p.close();
                        }

                        default -> throw new IllegalArgumentException("지원하지 않는 명령입니다.");
                    }
                if (m.requestId() != null) {
                    p.completed.add(m.requestId());
                    if (p.completed.size() > 2048)
                        p.completed.remove(p.completed.iterator().next());
                }
            } catch (IllegalArgumentException e) {
                failed = true;
                boolean limited =
                        e instanceof syncmusic.infrastructure.security.RequestLimits.LimitExceeded;
                if (!limited && p.name == null && m.type().equals("LOGIN"))
                    limits.failedLogin(
                            p.socket.getInetAddress().getHostAddress(),
                            Objects.toString(m.name(), ""));
                p.offer(
                        Message.notice(
                                        m.type().equals("IMPORT_ONLINE") ? "ONLINE_ERROR" : "ERROR",
                                        m.type().equals("IMPORT_ONLINE")
                                                ? m.requestId()
                                                : limited
                                                        ? "RATE_LIMITED"
                                                        : p.name == null
                                                                ? "AUTH_FAILED"
                                                                : "INVALID_REQUEST",
                                        m.type().equals("LOGIN")
                                                ? "아이디 또는 비밀번호를 확인하세요."
                                                : e.getMessage())
                                .correlated(m.requestId()));
            } catch (SQLException e) {
                failed = true;
                p.offer(dbError(e).correlated(m.requestId()));
            }
        } finally {
            metrics.request(m.type(), started, failed);
        }
    }

    private void remove(Peer p) {
        if (p.token != null) sessions.remove(p.token);
        if (peers.remove(p) && p.name != null && !closed)
            try {
                commands.execute(() -> {
                    try {
                        leave(p, true);
                    } catch (SQLException e) {
                        LOG.warn("Host transfer failed: {}", e.getSQLState());
                    }
                    broadcastCatalog();
                });
            } catch (RejectedExecutionException ignored) {
            }
    }

    private void finishOnline(Peer p, Message request, Song song, String error) {
        p.onlineBusy = false;
        if (closed || !peers.contains(p)) return;
        try {
            if (error != null) throw new IllegalArgumentException(error);
            Song saved = store.importOnline(song);
            p.offer(Message.onlineResult(request.requestId(), request.text(), saved));
        } catch (Exception e) {
            p.offer(
                    Message.notice(
                            "ONLINE_ERROR",
                            request.requestId(),
                            "인터넷 음악 준비 실패: " + e.getMessage()));
        }
    }

    @Override
    public synchronized void close() {
        onlineIo.shutdownNow();
        if (emailService != null) emailService.close();
        if (closed) return;
        closed = true;
        try {
            listener.close();
        } catch (IOException ignored) {
        }
        for (Peer p : List.copyOf(peers)) p.close();
        timer.shutdownNow();
        io.shutdownNow();
        commands.shutdownNow();
        roomWorkers.shutdownNow();
        if (files != null) files.close();
        for (ExecutorService executor : List.of(io, commands, roomWorkers, onlineIo, timer)) {
            try {
                executor.awaitTermination(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        sessions.clear();
        metrics.close();
        if (ownsStore) store.close();
    }

    private final class ListeningRoom {
        final String id;
        volatile String name;
        volatile RoomRecord record;
        volatile List<PlaylistItem> playlist = List.of();
        final syncmusic.network.dispatcher.SerialExecutor mailbox =
                new syncmusic.network.dispatcher.SerialExecutor(roomWorkers, 128);
        final AtomicBoolean tickQueued = new AtomicBoolean();
        final PlaybackQueue queue = new PlaybackQueue();
        long ownerDeadline;
        final Room state = new Room();
        volatile long currentItemId;
        String playToken;
        boolean counted;
        boolean pending;
        long deadline, startAt;
        final Set<Peer> expected = new HashSet<>(), ready = new HashSet<>();

        ListeningRoom(RoomRecord record) {
            this.record = record;
            this.id = record.id();
            this.name = record.name();
            queue.configure(record.shuffle(), PlaybackQueue.Repeat.valueOf(record.repeatMode()));
        }
    }

    private final class SessionContext implements CommandContext {
        private final Peer peer;

        SessionContext(Peer peer) {
            this.peer = peer;
        }

        public UserInfo user() {
            return peer.user;
        }

        public String nickname() {
            return peer.name;
        }

        public void requireRoom(Message message) {
            MusicServer.this.requireRoom(peer, message);
        }

        public void requireControl(Message message) {
            MusicServer.this.requireControl(peer, message);
        }

        public void broadcast(Message message) {
            MusicServer.this.broadcast(peer.room, message);
        }

        public void select(long item, String request) throws SQLException {
            MusicServer.this.select(peer.room, item(peer.room, item), true, request);
            broadcastState(peer.room);
        }

        public void step(boolean forward, String request) throws SQLException {
            long target = forward ? peer.room.queue.next(false) : peer.room.queue.previous();
            if (target == 0) throw new IllegalArgumentException("재생목록의 끝입니다.");
            peer.room.currentItemId = 0;
            select(target, request);
        }

        public void play() throws SQLException {
            playCurrent(peer.room);
            broadcastState(peer.room);
        }

        public void pause() {
            peer.room.pending = false;
            peer.room.state.apply(Message.command("PAUSE"), Message.now());
            broadcastState(peer.room);
        }

        public void seek(long position) {
            peer.room.state.apply(Message.command("SEEK", position), Message.now());
            broadcastState(peer.room);
        }

        public void add(Song song) throws SQLException {
            Song saved =
                    store.accountsEnabled()
                            ? available(song.id())
                            : store.add(song).stream()
                                    .map(PlaylistItem::song)
                                    .filter(v -> v.fileHash().equals(song.fileHash()))
                                    .findFirst()
                                    .orElseThrow();
            changedPlaylist(
                    peer.room,
                    roomStore.add(
                            peer.room.id,
                            List.of(saved),
                            peer.user == null ? null : peer.user.id()));
        }

        public void remove(long item) throws SQLException {
            changedPlaylist(peer.room, roomStore.remove(peer.room.id, item));
        }

        public void move(long item, long target) throws SQLException {
            changedPlaylist(peer.room, roomStore.move(peer.room.id, item, target));
        }

        public void moveDelta(long item, int delta) throws SQLException {
            int from = indexOf(peer.room, item), to = from + delta;
            if (from < 0 || to < 0 || to >= peer.room.playlist.size())
                throw new IllegalArgumentException("재생목록의 끝입니다.");
            move(item, peer.room.playlist.get(to).id());
        }

        public void ranking(ChartPeriod period) throws SQLException {
            peer.chartPeriod = period;
            store.invalidateCharts();
            peer.offer(Message.chart(period, store.rankings(period)));
        }

        public void home(boolean subscribe) throws SQLException {
            peer.homeSubscribed = subscribe;
            if (subscribe) sendHome(peer);
        }
    }

    private final class Peer {
        private final Set<String> completed = new LinkedHashSet<>();
        private final Socket socket;
        private final BlockingQueue<Message> outgoing = new ArrayBlockingQueue<>(128);
        private final AtomicBoolean ended = new AtomicBoolean();
        private volatile String name;
        private volatile UserInfo user;
        private volatile String token, personalToken;
        private volatile boolean onlineBusy;
        volatile boolean searchBusy;
        private long personalSong, joinedAt;
        private volatile ChartPeriod chartPeriod = ChartPeriod.ALL;
        private volatile boolean homeSubscribed;
        private final long connectedAt = System.currentTimeMillis();
        private volatile long sessionExpiresAt;
        private volatile long writingSince;
        private volatile ListeningRoom room;
        private final ArrayDeque<Message> incoming = new ArrayDeque<>();
        private boolean handling;
        private final AtomicBoolean closingQueued = new AtomicBoolean();

        Peer(Socket socket) {
            this.socket = socket;
        }

        synchronized void enqueue(Message m) {
            if (incoming.size() >= 64) throw new RejectedExecutionException("User mailbox full");
            incoming.add(m);
            if (!handling) dispatchNext();
        }

        private synchronized void dispatchNext() {
            Message m = incoming.poll();
            if (m == null || ended.get()) {
                handling = false;
                incoming.clear();
                return;
            }
            handling = true;
            ListeningRoom selected = room;
            boolean membership =
                    name == null
                            || selected == null
                            || Set.of("CREATE_ROOM", "JOIN_ROOM", "LEAVE_ROOM", "BYE")
                                    .contains(m.type());
            Runnable task =
                    () -> {
                        try {
                            if (membership) receive(this, m);
                            else
                                synchronized (selected) {
                                    receive(this, m);
                                }
                        } finally {
                            dispatchNext();
                        }
                    };
            try {
                if (membership) commands.execute(task);
                else selected.mailbox.execute(task);
            } catch (RejectedExecutionException e) {
                handling = false;
                incoming.clear();
                offer(
                        Message.notice("ERROR", "SERVER_BUSY", "서버가 처리 중입니다. 잠시 후 다시 시도하세요.")
                                .correlated(m.requestId()));
            }
        }

        void offer(Message m) {
            // Close outside the room transaction so a full queue cannot recursively
            // alter membership while a snapshot/catalog is being broadcast.
            if (!ended.get() && !outgoing.offer(m) && closingQueued.compareAndSet(false, true))
                io.execute(this::close);
        }

        void readLoop() {
            try (DataInputStream in = new DataInputStream(socket.getInputStream())) {
                syncmusic.network.Transport.handshake(socket);
                while (!ended.get()) {
                    Message m = Wire.read(in);
                    // DB 처리 중에도 네트워크 시계/연결 유지 응답은 즉시 보냅니다.
                    if (m.type().equals("PING")) {
                        if (!limits.allow("ping:" + socket.getRemoteSocketAddress(), 10, 1000)) {
                            close();
                            return;
                        }
                        offer(
                                new Message(
                                        "PONG",
                                        null,
                                        null,
                                        null,
                                        0,
                                        0,
                                        false,
                                        0,
                                        Message.now(),
                                        m.clientTime(),
                                        null,
                                        null));
                        continue;
                    }
                    try {
                        enqueue(m);
                    } catch (RejectedExecutionException e) {
                        offer(Message.notice("ERROR", null, "서버가 처리 중입니다. 잠시 후 다시 시도하세요."));
                    }
                }
            } catch (IOException ignored) {
            } finally {
                close();
            }
        }

        void writeLoop() {
            try (DataOutputStream out = new DataOutputStream(socket.getOutputStream())) {
                while (!ended.get()) {
                    Message m = outgoing.poll(1, TimeUnit.SECONDS);
                    if (m != null) {
                        writingSince = System.currentTimeMillis();
                        try {
                            Wire.write(out, m);
                        } finally {
                            writingSince = 0;
                        }
                    }
                }
            } catch (IOException | InterruptedException ignored) {
            } finally {
                close();
            }
        }

        void close() {
            if (!ended.compareAndSet(false, true)) return;
            try {
                socket.close();
            } catch (IOException ignored) {
            }
            remove(this);
        }
    }
}
