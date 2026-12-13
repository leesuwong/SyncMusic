package syncmusic;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.*;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Predicate;

@Timeout(15)
class ServerIntegrationTest {
    private MusicServer server;
    private String sharedRoom;
    private final List<Peer> peers = new ArrayList<>();

    @BeforeEach
    void start() throws Exception {
        server = new MusicServer("127.0.0.1", 0, new MemoryMusicStore());
    }

    @AfterEach
    void stop() throws Exception {
        for (Peer p : peers) p.close();
        server.close();
    }

    private Peer join(String name) throws Exception {
        Peer p = lobby(name);
        p.send(sharedRoom == null ? Message.createRoom("테스트 방") : Message.joinRoom(sharedRoom));
        sharedRoom = p.until(m -> m.type().equals("ROOM_JOINED")).roomId();
        p.until(m -> m.type().equals("STATE") && m.users().contains(name));
        return p;
    }

    private Peer lobby(String name) throws Exception {
        Peer p = raw();
        p.send(Message.hello(name));
        p.until(m -> m.type().equals("WELCOME"));
        return p;
    }

    private String create(Peer p, String name) throws Exception {
        p.send(Message.createRoom(name));
        String id = p.until(m -> m.type().equals("ROOM_JOINED")).roomId();
        p.until(m -> m.type().equals("STATE") && id.equals(m.roomId()));
        return id;
    }

    private Peer raw() throws Exception {
        Peer p = new Peer(server.port());
        peers.add(p);
        return p;
    }

    @Test
    void controlsBroadcastAndLateJoinGetsCurrentPlayback() throws Exception {
        Peer a = join("가"), b = join("나");
        a.send(Message.track("a".repeat(64), "테스트.wav", 100000));
        Message selected = b.until(m -> m.type().equals("STATE") && "테스트.wav".equals(m.title()));
        assertFalse(selected.playing());
        a.send(Message.command("PLAY"));
        b.until(m -> m.type().equals("STATE") && m.playing());
        a.send(Message.command("SEEK", 30000));
        Message seek = b.until(m -> m.type().equals("STATE") && m.position() >= 30000);
        Peer c = lobby("늦은 사용자");
        c.send(Message.joinRoom(sharedRoom));
        Message late = c.until(m -> m.type().equals("STATE"));
        assertEquals(seek.track(), late.track());
        assertTrue(late.playing());
        assertTrue(late.position() >= 30000 && late.position() < 35000);
        b.send(Message.command("PAUSE"));
        Message paused = c.until(m -> m.type().equals("STATE") && !m.playing());
        Message heartbeat =
                c.until(m -> m.type().equals("STATE") && m.serverTime() > paused.serverTime());
        assertEquals(paused.position(), heartbeat.position());
        b.send(Message.track("b".repeat(64), "다음.wav", 5000));
        Message next = c.until(m -> m.type().equals("STATE") && "다음.wav".equals(m.title()));
        assertEquals(0, next.position());
        assertFalse(next.playing());
    }

    @Test
    void blockedRecordingInOneRoomDoesNotBlockAnotherRoomsChat() throws Exception {
        server.close();
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        var store =
                new MemoryMusicStore() {
                    public void record(long id, String token) {
                        entered.countDown();
                        try {
                            if (!release.await(5, TimeUnit.SECONDS))
                                throw new AssertionError("release timeout");
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                        super.record(id, token);
                    }
                };
        server = new MusicServer("127.0.0.1", 0, store);
        Peer a = lobby("A"), b = lobby("B");
        create(a, "느린 DB 방");
        create(b, "독립된 방");
        a.send(Message.track("a".repeat(64), "slow", 30000));
        a.until(m -> m.type().equals("STATE") && m.track() != null);
        a.send(Message.command("PLAY"));
        assertTrue(entered.await(2, TimeUnit.SECONDS));
        try {
            long start = System.nanoTime();
            b.send(Message.chat("다른 방은 계속 대화"));
            assertEquals("다른 방은 계속 대화", b.until(m -> m.type().equals("CHAT")).text());
            assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start) < 1500);
        } finally {
            release.countDown();
        }
    }

    @Test
    void registeredMetadataTitleIsNotMistakenForAFilePath() throws Exception {
        Peer a = join("metadata");
        String hash = "f".repeat(64);
        a.send(Message.add(new syncmusic.model.Song(0, "밤 / 새벽", "가수", "night.wav", hash, 30000)));
        a.until(m -> m.type().equals("PLAYLIST") && m.playlist().size() == 1);
        a.send(Message.track(hash, "밤 / 새벽", 30000));
        a.send(Message.command("PLAY"));
        assertEquals("밤 / 새벽", a.until(m -> m.type().equals("STATE") && m.playing()).title());
    }

    @Test
    void chatAndDisconnectAreBroadcastAndNameCanBeReused() throws Exception {
        Peer a = join("가"), b = join("나");
        a.send(Message.chat("안녕하세요\n음악"));
        Message chat = b.until(m -> m.type().equals("CHAT"));
        assertEquals("가", chat.name());
        assertEquals("안녕하세요\n음악", chat.text());
        a.close();
        Message left = b.until(m -> m.type().equals("STATE") && !m.users().contains("가"));
        assertEquals(List.of("나"), left.users());
        join("가");
    }

    @Test
    void rejectsDuplicateNameAndInvalidCommandWithoutBreakingRoom() throws Exception {
        Peer a = join("가"), duplicate = raw();
        duplicate.send(Message.hello("가"));
        assertEquals("ERROR", duplicate.until(m -> m.type().equals("ERROR")).type());
        a.send(Message.command("PLAY"));
        a.until(m -> m.type().equals("ERROR"));
        a.send(Message.chat("still alive"));
        assertEquals("still alive", a.until(m -> m.type().equals("CHAT")).text());
    }

    @Test
    void pingEchoAndGracefulBye() throws Exception {
        Peer a = join("가"), b = join("나");
        a.send(Message.ping(1234));
        Message pong = a.until(m -> m.type().equals("PONG"));
        assertEquals(1234, pong.clientTime());
        a.send(Message.command("BYE"));
        b.until(m -> m.type().equals("STATE") && !m.users().contains("가"));
    }

    @Test
    void malformedPeerDoesNotAffectOthers() throws Exception {
        Peer a = join("가"), bad = raw();
        bad.out.writeInt(Wire.MAX_FRAME + 1);
        bad.out.flush();
        assertEquals(-1, bad.socket.getInputStream().read());
        a.send(Message.chat("ok"));
        assertEquals("ok", a.until(m -> m.type().equals("CHAT")).text());
    }

    @Test
    void clientReceivesStateAndDetectsServerShutdown() throws Exception {
        BlockingQueue<Message> received = new LinkedBlockingQueue<>();
        CountDownLatch disconnected = new CountDownLatch(1);
        try (MusicClient client =
                new MusicClient(
                        "127.0.0.1",
                        server.port(),
                        "실제 클라이언트",
                        received::add,
                        s -> disconnected.countDown())) {
            Message m;
            do {
                m = received.poll(3, TimeUnit.SECONDS);
                assertNotNull(m);
            } while (!m.type().equals("WELCOME"));
            assertTrue(client.send(Message.createRoom("클라이언트 방")));
            do {
                m = received.poll(3, TimeUnit.SECONDS);
                assertNotNull(m);
            } while (!m.type().equals("STATE"));
            assertTrue(m.users().contains("실제 클라이언트"));
            server.close();
            assertTrue(disconnected.await(3, TimeUnit.SECONDS));
            assertFalse(client.send(Message.chat("closed")));
        }
    }

    @Test
    void lobbyListsRoomsAndRejectsPlaybackAndChatBeforeJoin() throws Exception {
        Peer a = lobby("로비");
        assertTrue(a.until(m -> m.type().equals("ROOM_LIST")).rooms().isEmpty());
        a.send(Message.chat("not in a room"));
        a.until(m -> m.type().equals("ERROR"));
        a.send(Message.command("PLAY"));
        a.until(m -> m.type().equals("ERROR"));
        Peer b = lobby("방장");
        String id = create(b, "함께 듣기");
        Message list = a.until(m -> m.type().equals("ROOM_LIST") && !m.rooms().isEmpty());
        assertEquals(id, list.rooms().get(0).id());
        assertEquals(1, list.rooms().get(0).members());
    }

    @Test
    void roomChatMusicAndMembersAreIsolated() throws Exception {
        Peer a = lobby("A"), b = lobby("B"), c = lobby("C");
        String one = create(a, "첫 방"), two = create(b, "둘째 방");
        c.send(Message.joinRoom(one));
        c.until(m -> m.type().equals("STATE") && m.users().size() == 2);
        a.send(Message.track("a".repeat(64), "private-song", 10000));
        a.send(Message.command("PLAY"));
        a.send(Message.chat("첫 방만"));
        assertEquals("첫 방만", c.until(m -> m.type().equals("CHAT")).text());
        // PONG is a FIFO barrier: earlier broadcasts would have arrived before it.
        b.send(Message.ping(5678));
        while (true) {
            Message m = Wire.read(b.in);
            if (m.type().equals("PONG")) break;
            assertNotEquals("CHAT", m.type());
            if (m.type().equals("STATE")) {
                assertEquals(two, m.roomId());
                assertNull(m.track());
                assertEquals(List.of("B"), m.users());
            }
            if (m.type().equals("SYSTEM")) assertEquals(two, m.roomId());
        }
        b.send(Message.command("SEEK", 7000).inRoom(one));
        b.until(m -> m.type().equals("ERROR"));
        b.send(Message.chat("intruder").inRoom(one));
        b.until(m -> m.type().equals("ERROR"));
        c.send(Message.command("PAUSE"));
        Message state = c.until(m -> m.type().equals("STATE") && !m.playing());
        assertTrue(state.position() < 7000);
        assertEquals(Set.of("A", "C"), Set.copyOf(state.users()));
    }

    @Test
    void switchReceivesNewRoomStateAndRejectsOldRoomCommands() throws Exception {
        Peer a = lobby("A"), b = lobby("B");
        String one = create(a, "첫 방"), two = create(b, "둘째 방");
        a.send(Message.track("a".repeat(64), "first", 10000));
        a.until(m -> m.type().equals("STATE") && m.track() != null);
        b.send(Message.track("b".repeat(64), "second", 20000));
        b.send(Message.command("SEEK", 6000));
        b.until(m -> m.type().equals("STATE") && m.position() == 6000);
        a.send(Message.joinRoom(two));
        Message state = a.until(m -> m.type().equals("STATE") && two.equals(m.roomId()));
        assertEquals("second", state.title());
        assertEquals(6000, state.position());
        a.send(Message.command("PLAY").inRoom(one));
        a.until(m -> m.type().equals("ERROR"));
        a.send(Message.command("LIST_ROOMS"));
        Message list =
                a.until(m ->
                        m.type().equals("ROOM_LIST")
                                && m.rooms().size() == 2
                                && m.rooms().stream()
                                        .anyMatch(r -> r.id().equals(two) && r.members() == 2));
        assertEquals(
                0,
                list.rooms().stream()
                        .filter(r -> r.id().equals(one))
                        .findFirst()
                        .orElseThrow()
                        .members());
    }

    @Test
    void leavingStopsMembershipAndEmptyRoomKeepsItsPlaylist() throws Exception {
        Peer a = lobby("A"), b = lobby("B");
        String id = create(a, "잠깐 방");
        a.send(Message.track("a".repeat(64), "kept", 10000));
        a.send(Message.command("PLAY"));
        a.until(m -> m.type().equals("STATE") && m.playing());
        a.send(Message.command("LEAVE_ROOM"));
        a.until(m -> m.type().equals("ROOM_LEFT"));
        b.until(m ->
                m.type().equals("ROOM_LIST")
                        && m.rooms().stream().anyMatch(r -> r.id().equals(id) && r.members() == 0));
        a.send(Message.chat("gone").inRoom(id));
        a.until(m -> m.type().equals("ERROR"));
        b.send(Message.joinRoom(id));
        b.until(m -> m.type().equals("ROOM_JOINED"));
        assertEquals(
                1,
                b.until(m -> m.type().equals("PLAYLIST") && id.equals(m.roomId()))
                        .playlist()
                        .size());
        assertFalse(b.until(m -> m.type().equals("STATE")).playing());
    }

    @Test
    void disconnectKeepsEmptyRoomAndLeavesOtherRoomsIntact() throws Exception {
        Peer a = lobby("A"), b = lobby("B");
        String one = create(a, "첫 방"), two = create(b, "둘째 방");
        b.until(m -> m.type().equals("ROOM_LIST") && m.rooms().size() == 2);
        a.close();
        Message list =
                b.until(m ->
                        m.type().equals("ROOM_LIST")
                                && m.rooms().size() == 2
                                && m.rooms().stream()
                                        .anyMatch(r -> r.id().equals(one) && r.members() == 0));
        assertEquals(
                1,
                list.rooms().stream()
                        .filter(r -> r.id().equals(two))
                        .findFirst()
                        .orElseThrow()
                        .members());
        b.send(Message.chat("남은 방"));
        assertEquals("남은 방", b.until(m -> m.type().equals("CHAT")).text());
    }

    @Test
    void invalidRoomChangeKeepsCurrentMembership() throws Exception {
        Peer a = lobby("A"), b = lobby("B");
        String id = create(a, "첫 방");
        create(b, "둘째 방");
        for (Message invalid :
                List.of(
                        Message.createRoom(" "),
                        Message.createRoom("x".repeat(41)),
                        Message.createRoom("둘째 방"),
                        Message.joinRoom("missing"))) {
            a.send(invalid);
            a.until(m -> m.type().equals("ERROR"));
            a.send(Message.chat("여전히 첫 방"));
            assertEquals(id, a.until(m -> m.type().equals("CHAT")).roomId());
        }
    }

    @Test
    void concurrentDuplicateRoomCreationOnlyCreatesOneRoom() throws Exception {
        Peer a = lobby("A"), b = lobby("B");
        a.send(Message.createRoom("같은 이름"));
        b.send(Message.createRoom("같은 이름"));
        Message first = a.until(m -> m.type().equals("ROOM_JOINED") || m.type().equals("ERROR"));
        Message second = b.until(m -> m.type().equals("ROOM_JOINED") || m.type().equals("ERROR"));
        assertEquals(Set.of("ROOM_JOINED", "ERROR"), Set.of(first.type(), second.type()));
        a.send(Message.command("LIST_ROOMS"));
        assertEquals(
                1,
                a.until(m -> m.type().equals("ROOM_LIST") && !m.rooms().isEmpty()).rooms().size());
    }

    @Test
    void wildcardBindRejectsPlaintextAndLocalModeRemainsAvailable() throws Exception {
        assertThrows(
                IOException.class, () -> new MusicServer("0.0.0.0", 0, new MemoryMusicStore()));
        try (Peer p = new Peer(server.port())) {
            p.send(Message.hello("로컬 개발"));
            assertEquals("WELCOME", p.until(m -> m.type().equals("WELCOME")).type());
        }
    }

    @Test
    void concurrentCommandsHaveConsistentRevisionOrder() throws Exception {
        Peer a = join("가"), b = join("나"), observer = join("관찰자");
        a.send(Message.track("a".repeat(64), "song", 10000));
        observer.until(m -> m.type().equals("STATE") && m.track() != null);
        try (var ignored = new CloseableExecutor()) {
            Future<?> f1 =
                    ignored.executor.submit(() -> {
                        try {
                            for (int i = 0; i < 10; i++) a.send(Message.command("SEEK", i * 100));
                        } catch (IOException e) {
                            throw new UncheckedIOException(e);
                        }
                    });
            Future<?> f2 =
                    ignored.executor.submit(() -> {
                        try {
                            for (int i = 0; i < 10; i++) b.send(Message.command("PAUSE"));
                        } catch (IOException e) {
                            throw new UncheckedIOException(e);
                        }
                    });
            f1.get();
            f2.get();
            long revision = 1;
            while (revision < 21) {
                Message m = observer.until(v -> v.type().equals("STATE"));
                assertTrue(m.revision() >= revision);
                revision = m.revision();
            }
        }
    }

    private static class CloseableExecutor implements AutoCloseable {
        final ExecutorService executor = Executors.newFixedThreadPool(2);

        public void close() {
            executor.shutdownNow();
        }
    }

    private static class Peer implements AutoCloseable {
        String roomId;
        final Socket socket;
        final DataInputStream in;
        final DataOutputStream out;

        Peer(int port) throws Exception {
            socket = new Socket("127.0.0.1", port);
            socket.setSoTimeout(4000);
            in = new DataInputStream(socket.getInputStream());
            out = new DataOutputStream(socket.getOutputStream());
        }

        void send(Message m) throws IOException {
            if (m.roomId() == null
                    && Set.of(
                                    "CHAT",
                                    "TRACK",
                                    "PLAY",
                                    "PAUSE",
                                    "SEEK",
                                    "LEAVE_ROOM",
                                    "ADD_SONG",
                                    "LIST_PLAYLIST",
                                    "REMOVE_ITEM",
                                    "REORDER_ITEM")
                            .contains(m.type())) m = m.inRoom(roomId);
            Wire.write(out, m);
        }

        Message until(Predicate<Message> predicate) throws IOException {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (System.nanoTime() < deadline) {
                Message m = Wire.read(in);
                if (m.type().equals("ROOM_JOINED")) roomId = m.roomId();
                if (m.type().equals("ROOM_LEFT")) roomId = null;
                if (predicate.test(m)) return m;
            }
            throw new AssertionError("Expected message not received");
        }

        public void close() throws IOException {
            socket.close();
        }
    }
}
