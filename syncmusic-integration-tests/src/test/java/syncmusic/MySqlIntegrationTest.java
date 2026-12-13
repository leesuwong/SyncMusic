package syncmusic;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

import syncmusic.db.*;
import syncmusic.model.*;
import syncmusic.transfer.*;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Predicate;

@EnabledIfSystemProperty(named = "syncmusic.mysql", matches = "true")
@Timeout(45)
class MySqlIntegrationTest {
    @TempDir Path temporary;
    TestDatabase database;
    JdbcMusicStore store;

    final class Peer implements AutoCloseable {
        final MusicClient client;
        final BlockingQueue<Message> inbox = new LinkedBlockingQueue<>();
        final Message welcome;
        final FileTransferClient files;

        Peer(MusicServer server, String name, boolean signup) throws Exception {
            if (signup) store.register("user_" + name, "TestPassword9!", name);
            client =
                    new MusicClient(
                            "127.0.0.1",
                            server.port(),
                            Message.auth(false, "user_" + name, "TestPassword9!", name),
                            inbox::add,
                            s -> {});
            welcome = await(this, m -> m.type().equals("WELCOME"));
            files =
                    new FileTransferClient(
                            "127.0.0.1",
                            welcome.filePort(),
                            welcome.sessionToken(),
                            Files.createTempDirectory(temporary, "cache-"));
        }

        public void close() {
            files.close();
            client.close();
        }
    }

    @BeforeEach
    void setup() throws Exception {
        database = new TestDatabase();
        database.reset();
        store = database.store;
    }

    @Test
    void disablingReconnectClosesAfterConnectionLoss() throws Exception {
        try (MusicServer server = new MusicServer("127.0.0.1", 0, store);
                Peer peer = new Peer(server, "no_retry", true)) {
            peer.client.setReconnectEnabled(false);
            server.close();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (!peer.client.isClosed() && System.nanoTime() < deadline) Thread.sleep(20);
            assertTrue(peer.client.isClosed());
            peer.client.reconnectNow();
            assertTrue(peer.client.isClosed());
        }
    }

    @Test
    void playlistContributorsSurviveRestartAndLateJoin() throws Exception {
        Song song = database.song(temporary, 42, 30000);
        String room;
        try (var server = new MusicServer("127.0.0.1", 0, store);
                var peer = new Peer(server, "contributor", true)) {
            room = room(peer);
            peer.client.send(Message.add(song).inRoom(room));
            var list = await(peer, m -> m.type().equals("PLAYLIST") && m.playlist().size() == 1);
            assertEquals(List.of("contributor"), list.users());
        }
        try (var server = new MusicServer("127.0.0.1", 0, store);
                var peer = new Peer(server, "late_guest", true)) {
            peer.client.send(Message.joinRoom(room));
            var list = await(peer, m -> m.type().equals("PLAYLIST") && m.playlist().size() == 1);
            assertEquals(List.of("contributor"), list.users());
            assertEquals(song.id(), list.playlist().get(0).song().id());
        }
    }

    @Test
    void uploadQuotaDeduplicatesAndRollsBackRejectedFiles() throws Exception {
        var user = store.register("quota_user", "TestPassword9!", "용량 검사");
        Path first = TestDatabase.wav(temporary, 91, 500),
                second = TestDatabase.wav(temporary, 92, 500);
        String old = System.getProperty("syncmusic.upload.quotaBytes");
        System.setProperty("syncmusic.upload.quotaBytes", Long.toString(Files.size(first)));
        try {
            Song saved =
                    store.uploadForUser(
                            user.id(),
                            TestDatabase.metadata(first, 500),
                            first,
                            Files.size(first),
                            "audio/wav");
            assertEquals(
                    saved.id(),
                    store.uploadForUser(
                                    user.id(),
                                    TestDatabase.metadata(first, 500),
                                    first,
                                    Files.size(first),
                                    "audio/wav")
                            .id());
            assertThrows(
                    IllegalArgumentException.class,
                    () ->
                            store.uploadForUser(
                                    user.id(),
                                    TestDatabase.metadata(second, 500),
                                    second,
                                    Files.size(second),
                                    "audio/wav"));
            assertEquals(1, database.scalar("SELECT COUNT(*) FROM user_uploads"));
            assertEquals(1, database.scalar("SELECT COUNT(*) FROM songs"));
        } finally {
            if (old == null) System.clearProperty("syncmusic.upload.quotaBytes");
            else System.setProperty("syncmusic.upload.quotaBytes", old);
        }
    }

    @Test
    void legacyPasswordHashUpgradesOnlyAfterSuccessfulLogin() throws Exception {
        String password = "TestPassword9!";
        var user = store.register("legacy_user", password, "기존 사용자");
        byte[] salt = new byte[16];
        new java.security.SecureRandom().nextBytes(salt);
        var spec = new javax.crypto.spec.PBEKeySpec(password.toCharArray(), salt, 210000, 256);
        byte[] hash =
                javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                        .generateSecret(spec)
                        .getEncoded();
        spec.clearPassword();
        String legacy =
                "pbkdf2-sha256:210000:"
                        + Base64.getEncoder().encodeToString(salt)
                        + ":"
                        + Base64.getEncoder().encodeToString(hash);
        try (var c = database.db.open();
                var s = c.prepareStatement("UPDATE users SET password_hash=? WHERE id=?")) {
            s.setString(1, legacy);
            s.setLong(2, user.id());
            s.executeUpdate();
        }
        assertThrows(
                IllegalArgumentException.class,
                () -> store.login("legacy_user", "WrongPassword9!"));
        assertEquals(
                1,
                database.scalar(
                        "SELECT COUNT(*) FROM users WHERE password_hash LIKE"
                                + " 'pbkdf2-sha256:210000:%'"));
        assertEquals(user, store.login("legacy_user", password));
        assertEquals(
                1,
                database.scalar(
                        "SELECT COUNT(*) FROM users WHERE password_hash LIKE"
                                + " 'pbkdf2-sha256:600000:%'"));
    }

    @Test
    @Timeout(50)
    void absentHostTransfersAfterRealThirtySecondGraceAndCannotReclaim() throws Exception {
        try (MusicServer server = new MusicServer("127.0.0.1", 0, store);
                Peer host = new Peer(server, "host", true);
                Peer guest = new Peer(server, "guest", true)) {
            String room = room(host);
            guest.client.send(Message.joinRoom(room));
            await(guest, m -> m.type().equals("ROOM_JOINED"));
            long start = System.nanoTime();
            host.close();
            boolean transferred = false;
            while (System.nanoTime() - start < TimeUnit.SECONDS.toNanos(36)) {
                Message m = guest.inbox.poll(250, TimeUnit.MILLISECONDS);
                if (m != null
                        && m.type().equals("ROOM_LIST")
                        && m.rooms().stream()
                                .anyMatch(v ->
                                        v.id().equals(room)
                                                && Objects.equals(
                                                        v.ownerId(), guest.welcome.user().id()))) {
                    transferred = true;
                    break;
                }
            }
            assertTrue(transferred);
            assertTrue(System.nanoTime() - start >= TimeUnit.SECONDS.toNanos(29));
            try (Peer returning = new Peer(server, "host", false)) {
                returning.client.send(Message.joinRoom(room));
                await(returning, m -> m.type().equals("ROOM_JOINED"));
                returning.client.send(Message.command("DELETE_ROOM").inRoom(room));
                await(returning, m -> m.type().equals("ERROR"));
                assertEquals(guest.welcome.user().id(), store.rooms().all().get(0).ownerId());
            }
        }
    }

    @Test
    void favoriteCommandIsPrivateAndIdempotent() throws Exception {
        Song song = database.song(temporary, 88, 500);
        try (MusicServer server = new MusicServer("127.0.0.1", 0, store);
                Peer a = new Peer(server, "favorite", true);
                Peer b = new Peer(server, "other", true)) {
            for (int i = 0; i < 2; i++) {
                a.client.send(Message.item("FAVORITE", song.id(), 0));
                await(a, m -> m.type().equals("SYSTEM") && m.text().contains("좋아하는 곡"));
            }
            long favorite =
                    store.collections(a.welcome.user().id()).stream()
                            .filter(v -> v.name().equals("좋아하는 곡"))
                            .findFirst()
                            .orElseThrow()
                            .id();
            assertEquals(1, store.personal(a.welcome.user().id(), favorite).size());
            assertThrows(
                    IllegalArgumentException.class,
                    () -> store.personal(b.welcome.user().id(), favorite));
        }
    }

    @Test
    void explicitFavoritesArePrivatePersistentAndDoNotCountAsPlayback() throws Exception {
        Song song = database.song(temporary, 89, 500);
        try (var server = new MusicServer("127.0.0.1", 0, store)) {
            long user;
            try (var a = new Peer(server, "explicit_fav", true);
                    var b = new Peer(server, "private_fav", true)) {
                user = a.welcome.user().id();
                String room = room(a);
                long history = database.scalar("SELECT COUNT(*) FROM play_history");
                var request =
                        Message.notice("SET_FAVORITE", Long.toString(song.id()), "true")
                                .identified();
                a.client.send(request);
                await(
                        a,
                        m ->
                                m.type().equals("FAVORITES")
                                        && request.requestId().equals(m.requestId()));
                a.client.send(request);
                var query = Message.command("FAVORITES").identified();
                a.client.send(query);
                await(
                        a,
                        m ->
                                m.type().equals("FAVORITES")
                                        && query.requestId().equals(m.requestId()));
                assertEquals(1, store.favorites(user).size());
                assertTrue(store.favorites(b.welcome.user().id()).isEmpty());
                var invalid = Message.notice("SET_FAVORITE", "-1", "true").identified();
                a.client.send(invalid);
                await(
                        a,
                        m -> m.type().equals("ERROR") && invalid.requestId().equals(m.requestId()));
                assertEquals(1, store.favorites(user).size());
                assertEquals(history, database.scalar("SELECT COUNT(*) FROM play_history"));
                a.client.logout();
            }
            try (var secondPc = new Peer(server, "explicit_fav", false)) {
                secondPc.client.send(Message.command("FAVORITES"));
                var snapshot = await(secondPc, m -> m.type().equals("FAVORITES"));
                var rows =
                        new com.fasterxml.jackson.databind.ObjectMapper()
                                .readValue(snapshot.text(), FavoriteEntry[].class);
                assertEquals(song.id(), rows[0].song().id());
                for (int i = 0; i < 2; i++) {
                    var request =
                            Message.notice("SET_FAVORITE", Long.toString(song.id()), "false")
                                    .identified();
                    secondPc.client.send(request);
                    await(
                            secondPc,
                            m ->
                                    m.type().equals("FAVORITES")
                                            && request.requestId().equals(m.requestId()));
                }
                assertTrue(store.favorites(user).isEmpty());
            }
        }
    }

    @Test
    void accountSettingsAndInvitationsUseAuthenticatedSession() throws Exception {
        try (var server = new MusicServer("127.0.0.1", 0, store);
                var a = new Peer(server, "settings_a", true);
                var b = new Peer(server, "settings_b", true)) {
            String room = room(a);
            long id = a.welcome.user().id();
            a.client.send(Message.notice("ACCOUNT_NICKNAME", null, "새 닉네임").identified());
            var renamed = await(a, m -> m.type().equals("ACCOUNT_UPDATED"));
            assertEquals("새 닉네임", renamed.user().nickname());
            assertEquals("settings_b", store.login("user_settings_b", "TestPassword9!").nickname());
            a.client.send(Message.notice("INVITE_USER", "user_settings_b", null).inRoom(room));
            var invite = await(b, m -> m.type().equals("ROOM_INVITE"));
            assertEquals(room, invite.roomId());
            assertEquals("새 닉네임", invite.name());
            var wrong =
                    Message.notice(
                                    "ACCOUNT_PASSWORD",
                                    null,
                                    "{\"current\":\"incorrect\",\"next\":\"Replacement9!\"}")
                            .identified();
            a.client.send(wrong);
            await(a, m -> m.type().equals("ERROR") && wrong.requestId().equals(m.requestId()));
            assertEquals(id, store.login("user_settings_a", "TestPassword9!").id());
            a.client.send(
                    Message.notice(
                                    "ACCOUNT_PASSWORD",
                                    null,
                                    "{\"current\":\"TestPassword9!\",\"next\":\"Replacement9!\"}")
                            .identified());
            var changed = await(a, m -> m.type().equals("ACCOUNT_UPDATED"));
            assertNotNull(changed.resumeSession());
            assertThrows(
                    IllegalArgumentException.class,
                    () -> store.login("user_settings_a", "TestPassword9!"));
            assertEquals(id, store.login("user_settings_a", "Replacement9!").id());
            assertThrows(
                    IllegalArgumentException.class,
                    () -> store.sessions().rotate(a.welcome.resumeSession().token()));
            assertTrue(a.client.isConnected());
            assertEquals(0, database.scalar("SELECT COUNT(*) FROM play_history"));
        }
    }

    @Test
    void verifiedEmailRegistrationAndResetWorkOverTcpAndCloseSessions() throws Exception {
        var mail = new LinkedBlockingQueue<String>();
        try (var server = new MusicServer("127.0.0.1", 0, store)) {
            server.configureEmail((email, code) -> mail.add(code), new byte[32]);
            assertEquals(
                    "SERVER_READY",
                    syncmusic.auth.AuthGateway.exchange(
                                    "127.0.0.1", server.port(), Message.command("AUTH_PROBE"))
                            .type());
            assertEquals(
                    "ERROR",
                    syncmusic.auth.AuthGateway.exchange(
                                    "127.0.0.1",
                                    server.port(),
                                    Message.auth(true, "bypass_user", "TestPassword9!", "bypass"))
                            .type());
            var requested =
                    email(
                            server,
                            new EmailAction(
                                    "REQUEST",
                                    "REGISTER",
                                    "user_mail",
                                    "mail@example.test",
                                    null,
                                    null,
                                    null,
                                    null,
                                    null));
            String code = mail.poll(3, TimeUnit.SECONDS);
            assertNotNull(code);
            var proof =
                    email(
                            server,
                            new EmailAction(
                                    "VERIFY",
                                    null,
                                    null,
                                    null,
                                    code,
                                    null,
                                    null,
                                    null,
                                    requested.challenge()));
            assertTrue(proof.ok());
            assertTrue(
                    email(
                                    server,
                                    new EmailAction(
                                            "FINISH",
                                            null,
                                            null,
                                            null,
                                            null,
                                            proof.grant(),
                                            "TestPassword9!",
                                            "mail",
                                            null))
                            .ok());
            try (var peer = new Peer(server, "mail", false)) {
                peer.client.setReconnectEnabled(false);
                var reset =
                        email(
                                server,
                                new EmailAction(
                                        "REQUEST",
                                        "RESET",
                                        "user_mail",
                                        "mail@example.test",
                                        null,
                                        null,
                                        null,
                                        null,
                                        null));
                var verified =
                        email(
                                server,
                                new EmailAction(
                                        "VERIFY",
                                        null,
                                        null,
                                        null,
                                        mail.poll(3, TimeUnit.SECONDS),
                                        null,
                                        null,
                                        null,
                                        reset.challenge()));
                assertTrue(verified.ok());
                assertTrue(
                        email(
                                        server,
                                        new EmailAction(
                                                "FINISH",
                                                null,
                                                null,
                                                null,
                                                null,
                                                verified.grant(),
                                                "Replacement9!",
                                                null,
                                                null))
                                .ok());
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                while (peer.client.isConnected() && System.nanoTime() < deadline) Thread.sleep(20);
                assertFalse(peer.client.isConnected());
                assertThrows(
                        IllegalArgumentException.class,
                        () -> store.sessions().rotate(peer.welcome.resumeSession().token()));
                assertEquals(
                        peer.welcome.user().id(), store.login("user_mail", "Replacement9!").id());
            }
        }
    }

    private EmailResult email(MusicServer server, EmailAction request) throws Exception {
        var json = new com.fasterxml.jackson.databind.ObjectMapper();
        var result =
                syncmusic.auth.AuthGateway.exchange(
                        "127.0.0.1",
                        server.port(),
                        Message.notice("EMAIL", null, json.writeValueAsString(request))
                                .identified());
        assertEquals("EMAIL_RESULT", result.type());
        return json.readValue(result.text(), EmailResult.class);
    }

    @AfterEach
    void closeDatabase() {
        if (database != null) database.db.close();
    }

    Message await(Peer peer, Predicate<Message> predicate) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < end) {
            Message m = peer.inbox.poll(200, TimeUnit.MILLISECONDS);
            if (m != null && predicate.test(m)) return m;
        }
        throw new AssertionError("서버 이벤트 대기 시간 초과");
    }

    String room(Peer peer) throws Exception {
        peer.client.send(Message.createRoom("밤의 방"));
        String id = await(peer, m -> m.type().equals("ROOM_JOINED")).roomId();
        // Fixtures explicitly add the legacy-library songs to this new room.
        for (var item : store.playlist()) peer.client.send(Message.add(item.song()).inRoom(id));
        if (!store.playlist().isEmpty())
            await(peer, m -> m.type().equals("PLAYLIST") && m.playlist().size() == storeSize());
        return id;
    }

    int storeSize() {
        try {
            return store.playlist().size();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    long count(long song) throws Exception {
        return database.scalar("SELECT COUNT(*) FROM play_history WHERE song_id=" + song);
    }

    List<PlaylistItem> addSongs(int number, int millis) throws Exception {
        for (int i = 1; i <= number; i++) store.add(database.song(temporary, i, millis));
        return store.playlist();
    }

    Message start(Peer a, Peer b, String room, PlaylistItem row) throws Exception {
        long roomItem =
                store.rooms().playlist(room).stream()
                        .filter(i -> i.song().id() == row.song().id())
                        .findFirst()
                        .orElseThrow()
                        .id();
        a.client.send(Message.item("PLAY_ITEM", roomItem, 0).inRoom(room));
        Message preparing =
                await(
                        a,
                        m ->
                                m.type().equals("STATE")
                                        && m.preparing()
                                        && row.song().fileHash().equals(m.track()));
        assertEquals(0, count(row.song().id()));
        a.files.ensure(row.song(), p -> {});
        b.files.ensure(row.song(), p -> {});
        a.client.send(
                Message.command("READY")
                        .session(preparing.playbackSessionId(), false, 0)
                        .inRoom(room));
        assertEquals(0, count(row.song().id()));
        b.client.send(
                Message.command("READY")
                        .session(preparing.playbackSessionId(), false, 0)
                        .inRoom(room));
        return await(a, m -> m.type().equals("STATE") && m.playing());
    }

    @Test
    void uploadsDownloadsDeduplicatesAndPersistsBinaryAcrossRestart() throws Exception {
        Path source = TestDatabase.wav(temporary, 1, 1200);
        Song metadata = TestDatabase.metadata(source, 1200);
        Song saved;
        String persistedRoom;
        try (MusicServer server = new MusicServer("127.0.0.1", 0, store);
                Peer a = new Peer(server, "alice", true)) {
            List<Double> upload = new ArrayList<>();
            saved = a.files.upload(metadata, source, upload::add);
            assertEquals(1, upload.get(upload.size() - 1));
            assertEquals(saved.id(), a.files.upload(metadata, source, p -> {}).id());
            assertEquals(1, database.scalar("SELECT COUNT(*) FROM song_files"));
            assertEquals(
                    Files.size(source),
                    database.scalar("SELECT OCTET_LENGTH(file_data) FROM song_files"));
            Path received = a.files.ensure(saved, p -> {});
            assertArrayEquals(Files.readAllBytes(source), Files.readAllBytes(received));
            persistedRoom = room(a);
            a.client.send(Message.add(saved).inRoom(persistedRoom));
            await(a, m -> m.type().equals("PLAYLIST") && m.playlist().size() == 1);
        }
        Files.delete(source);
        try (MusicServer server = new MusicServer("127.0.0.1", 0, new JdbcMusicStore(database.db));
                Peer a = new Peer(server, "alice", false)) {
            a.client.send(Message.joinRoom(persistedRoom));
            await(a, m -> m.type().equals("ROOM_JOINED"));
            assertEquals(
                    saved.id(),
                    await(a, m -> m.type().equals("PLAYLIST") && persistedRoom.equals(m.roomId()))
                            .playlist()
                            .get(0)
                            .song()
                            .id());
            assertFalse(await(a, m -> m.type().equals("STATE")).playing());
            Path downloaded = a.files.ensure(saved, p -> {});
            assertEquals(saved.fileHash(), LocalTrack.read(downloaded).hash());
            server.close();
            assertEquals(downloaded, a.files.ensure(saved, p -> {}));
        }
    }

    @Test
    void automaticReconnectRestoresRoomAndRotatesCredentialAcrossServerRestart() throws Exception {
        addSongs(1, 30000);
        MusicServer server = new MusicServer("127.0.0.1", 0, store);
        try (Peer a = new Peer(server, "alice", true);
                Peer b = new Peer(server, "bob", true)) {
            int port = server.port();
            String room = room(a);
            b.client.send(Message.joinRoom(room));
            await(b, m -> m.type().equals("ROOM_JOINED"));
            String oldToken = a.welcome.resumeSession().token();
            assertNotEquals(oldToken, a.welcome.sessionToken());
            server.close();
            await(a, m -> m.type().equals("CONNECTION_RETRY"));
            assertFalse(a.client.send(Message.chat("not replayed").inRoom(room)));
            server = new MusicServer("127.0.0.1", port, store);
            Message restored = await(a, m -> m.type().equals("WELCOME"));
            assertNotEquals(oldToken, restored.resumeSession().token());
            assertEquals(room, await(a, m -> m.type().equals("ROOM_JOINED")).roomId());
            Message state = await(a, m -> m.type().equals("STATE") && m.users().size() == 2);
            assertFalse(state.playing());
            assertEquals(a.welcome.user().id(), store.rooms().all().get(0).ownerId());
            assertThrows(IllegalArgumentException.class, () -> store.sessions().rotate(oldToken));
            a.client.send(Message.chat("복구 후 한글 🎵").inRoom(room));
            await(b, m -> m.type().equals("CHAT"));
            a.client.logout();
            await(
                    b,
                    m ->
                            m.type().equals("ROOM_LIST")
                                    && m.rooms().stream()
                                            .anyMatch(r ->
                                                    Objects.equals(
                                                            r.ownerId(), b.welcome.user().id())));
            assertThrows(
                    IllegalArgumentException.class,
                    () -> store.sessions().rotate(restored.resumeSession().token()));
        } finally {
            server.close();
        }
    }

    @Test
    void resumeTokensAreHashedSingleUseAndExpire() throws Exception {
        UserInfo user = store.register("session_user", "TestPassword9!", "세션");
        var clock =
                java.time.Clock.fixed(
                        java.time.Instant.parse("2026-11-26T00:00:00Z"), java.time.ZoneOffset.UTC);
        var repository =
                new syncmusic.infrastructure.database.JdbcSessionRepository(database.db, clock);
        ResumeSession first = repository.issue(user.id());
        try (var c = database.db.open();
                var s =
                        c.prepareStatement(
                                "SELECT token_hash FROM auth_sessions WHERE user_id=?")) {
            s.setLong(1, user.id());
            try (var result = s.executeQuery()) {
                assertTrue(result.next());
                assertNotEquals(first.token(), result.getString(1));
                assertEquals(64, result.getString(1).length());
            }
        }
        var rotated = repository.rotate(first.token());
        assertEquals(user, rotated.user());
        assertThrows(IllegalArgumentException.class, () -> repository.rotate(first.token()));
        var expired =
                new syncmusic.infrastructure.database.JdbcSessionRepository(
                        database.db, java.time.Clock.offset(clock, java.time.Duration.ofHours(13)));
        assertThrows(
                IllegalArgumentException.class, () -> expired.rotate(rotated.session().token()));
    }

    @Test
    void individualSongCanBeSavedWithoutJoiningRoom() throws Exception {
        Song song = database.song(temporary, 1, 1000);
        try (var server = new MusicServer("127.0.0.1", 0, store);
                var peer = new Peer(server, "listener", true)) {
            peer.client.send(Message.personalCommand("SAVE_SHARED", 0, song.id(), 0, "검색에서 저장"));
            Message saved =
                    await(peer, m -> m.type().equals("PERSONAL_ITEMS") && m.playlist().size() == 1);
            assertEquals(song.id(), saved.playlist().get(0).song().id());
        }
    }

    @Test
    void roomListsAreIsolatedAndHostPermissionsUseAuthenticatedIds() throws Exception {
        Song first = database.song(temporary, 1, 30000),
                second = database.song(temporary, 2, 30000);
        try (MusicServer server = new MusicServer("127.0.0.1", 0, store);
                Peer a = new Peer(server, "alice", true);
                Peer b = new Peer(server, "bob", true);
                Peer c = new Peer(server, "carol", true)) {
            String one = room(a);
            c.client.send(Message.createRoom("별도 음악방"));
            String two = await(c, m -> m.type().equals("ROOM_JOINED")).roomId();
            b.client.send(Message.joinRoom(one));
            await(b, m -> m.type().equals("ROOM_JOINED"));
            b.client.send(Message.add(first).inRoom(one));
            var added = await(a, m -> m.type().equals("PLAYLIST") && m.playlist().size() == 1);
            long id = added.playlist().get(0).id();
            assertEquals(List.of("bob"), added.users());
            assertEquals("bob", store.rooms().contributors(one).get(id));
            assertTrue(store.rooms().playlist(two).isEmpty());
            b.client.send(Message.item("PLAY_ITEM", id, 0).inRoom(one));
            assertTrue(await(b, m -> m.type().equals("ERROR")).text().contains("방장"));
            b.client.send(Message.item("REMOVE_ITEM", id, 0).inRoom(one));
            await(b, m -> m.type().equals("ERROR"));
            c.client.send(Message.add(second).inRoom(one));
            await(c, m -> m.type().equals("ERROR"));
            b.client.send(Message.item("SHARE_SONG", second.id(), 0).inRoom(one));
            await(a, m -> m.type().equals("PLAYLIST") && m.playlist().size() == 2);
            assertNull(await(b, m -> m.type().equals("STATE") && one.equals(m.roomId())).track());
            a.client.send(Message.notice("ROOM_SETTINGS", null, "ALL:true:ONE").inRoom(one));
            await(
                    b,
                    m ->
                            m.type().equals("ROOM_LIST")
                                    && m.rooms().stream()
                                            .anyMatch(r ->
                                                    r.id().equals(one) && r.everyoneControls()));
            b.client.send(Message.item("REMOVE_ITEM", id, 0).inRoom(one));
            await(a, m -> m.type().equals("PLAYLIST") && m.playlist().size() == 1);
            a.client.send(Message.item("TRANSFER_HOST", b.welcome.user().id(), 0).inRoom(one));
            await(
                    b,
                    m ->
                            m.type().equals("ROOM_LIST")
                                    && m.rooms().stream()
                                            .anyMatch(r ->
                                                    r.id().equals(one)
                                                            && Objects.equals(
                                                                    r.ownerId(),
                                                                    b.welcome.user().id())));
            a.client.send(Message.command("DELETE_ROOM").inRoom(one));
            await(a, m -> m.type().equals("ERROR"));
            b.client.send(Message.item("KICK", a.welcome.user().id(), 0).inRoom(one));
            await(a, m -> m.type().equals("ROOM_LEFT"));
            b.client.send(Message.command("DELETE_ROOM").inRoom(one));
            await(b, m -> m.type().equals("ROOM_LEFT"));
            assertEquals(List.of(two), store.rooms().all().stream().map(RoomRecord::id).toList());
            assertEquals(2, database.scalar("SELECT COUNT(*) FROM song_files"));
        }
    }

    @Test
    void explicitLeaveTransfersHostAndUnexpectedDisconnectAllowsThirtySecondRecovery()
            throws Exception {
        try (MusicServer server = new MusicServer("127.0.0.1", 0, store);
                Peer a = new Peer(server, "alice", true);
                Peer b = new Peer(server, "bob", true)) {
            String room = room(a);
            b.client.send(Message.joinRoom(room));
            await(b, m -> m.type().equals("ROOM_JOINED"));
            a.close();
            await(
                    b,
                    m ->
                            m.type().equals("ROOM_LIST")
                                    && m.rooms().stream()
                                            .anyMatch(
                                                    r -> r.id().equals(room) && r.members() == 1));
            assertEquals(a.welcome.user().id(), store.rooms().all().get(0).ownerId());
            try (Peer returning = new Peer(server, "alice", false)) {
                returning.client.send(Message.joinRoom(room));
                await(returning, m -> m.type().equals("ROOM_JOINED"));
                returning.client.send(
                        Message.notice("ROOM_SETTINGS", null, "HOST:false:ALL").inRoom(room));
                await(
                        b,
                        m ->
                                m.type().equals("ROOM_LIST")
                                        && m.rooms().stream()
                                                .anyMatch(r -> "ALL".equals(r.repeatMode())));
                returning.client.send(Message.command("LEAVE_ROOM").inRoom(room));
                await(returning, m -> m.type().equals("ROOM_LEFT"));
                await(
                        b,
                        m ->
                                m.type().equals("ROOM_LIST")
                                        && m.rooms().stream()
                                                .anyMatch(r ->
                                                        Objects.equals(
                                                                r.ownerId(),
                                                                b.welcome.user().id())));
                returning.client.send(Message.joinRoom(room));
                await(returning, m -> m.type().equals("ROOM_JOINED"));
                returning.client.send(
                        Message.notice("ROOM_SETTINGS", null, "ALL:false:OFF").inRoom(room));
                await(returning, m -> m.type().equals("ERROR"));
            }
        }
    }

    @Test
    void onlineMetadataPersistsWithoutBlobAndWorksInBothPlaylists() throws Exception {
        Song remote = syncmusic.online.AudiusClient.parse(AudiusClientTest.track());
        Song saved = store.importOnline(remote);
        assertEquals(saved.id(), store.importOnline(remote).id());
        assertEquals(1, database.scalar("SELECT COUNT(*) FROM songs"));
        assertEquals(0, database.scalar("SELECT COUNT(*) FROM song_files"));
        UserInfo user = store.register("internet_listener", "TestPassword9!", "음악 검색");
        long collection = store.createCollection(user.id(), "인터넷 곡");
        store.addPersonal(user.id(), collection, List.of(saved.id()));
        store.add(saved);
        JdbcMusicStore reopened = new JdbcMusicStore(database.db);
        assertEquals(saved, reopened.personal(user.id(), collection).get(0).song());
        assertEquals(saved, reopened.playlist().get(0).song());
        assertTrue(reopened.song(saved.id()).available());
        assertThrows(
                IOException.class,
                () -> reopened.download(saved.id(), new ByteArrayOutputStream()));
        String session = UUID.randomUUID().toString();
        reopened.recordPersonal(user.id(), saved.id(), session);
        reopened.recordPersonal(user.id(), saved.id(), session);
        assertEquals(1, reopened.rankings().get(0).playCount());
    }

    @Test
    void accountsUseSaltedHashesAndPersonalListsEnforceOwnership() throws Exception {
        UserInfo a = store.register("account_a", "TestPassword9!", "가"),
                b = store.register("account_b", "TestPassword9!", "나");
        assertEquals(a, store.login("account_a", "TestPassword9!"));
        assertThrows(IllegalArgumentException.class, () -> store.login("account_a", "wrong"));
        assertEquals(2, database.scalar("SELECT COUNT(DISTINCT password_hash) FROM users"));
        assertEquals(
                0,
                database.scalar("SELECT COUNT(*) FROM users WHERE password_hash='TestPassword9!'"));
        long id = store.createCollection(a.id(), "내 밤");
        Song first = database.song(temporary, 1, 1000), second = database.song(temporary, 2, 1100);
        List<PlaylistItem> rows =
                store.addPersonal(a.id(), id, List.of(first.id(), second.id(), first.id()));
        assertEquals(2, rows.size());
        assertThrows(IllegalArgumentException.class, () -> store.personal(b.id(), id));
        assertThrows(
                IllegalArgumentException.class,
                () -> store.addPersonal(b.id(), id, List.of(first.id())));
        assertThrows(IllegalArgumentException.class, () -> store.deleteCollection(b.id(), id));
        assertThrows(
                IllegalArgumentException.class,
                () -> store.reorderPersonal(b.id(), id, rows.get(0).id(), 0));
        store.reorderPersonal(a.id(), id, rows.get(0).id(), rows.get(1).id());
        assertEquals(second.id(), store.personal(a.id(), id).get(0).song().id());
        store.renameCollection(a.id(), id, "새벽");
        assertTrue(
                new JdbcMusicStore(database.db)
                        .collections(a.id()).stream().anyMatch(p -> p.name().equals("새벽")));
        store.removePersonal(a.id(), id, rows.get(0).id());
        assertEquals(1, store.personal(a.id(), id).size());
        store.deleteCollection(a.id(), id);
        assertThrows(IllegalArgumentException.class, () -> store.personal(a.id(), id));
    }

    @Test
    void rejectsBadHashesTypesOversizedTransfersAndExpiredSessions() throws Exception {
        Path source = TestDatabase.wav(temporary, 1, 1000);
        Song good = TestDatabase.metadata(source, 1000);
        Song bad = new Song(0, good.title(), null, good.fileName(), "0".repeat(64), 1000);
        try (MusicServer server = new MusicServer("127.0.0.1", 0, store);
                Peer a = new Peer(server, "alice", true)) {
            assertThrows(IOException.class, () -> a.files.upload(bad, source, p -> {}));
            Path fake = temporary.resolve("fake.mp3");
            Files.writeString(fake, "This is not an MP3 audio file.");
            assertThrows(
                    IOException.class,
                    () -> a.files.upload(TestDatabase.metadata(fake, 1000), fake, p -> {}));
            try (Socket socket = new Socket("127.0.0.1", server.filePort());
                    DataOutputStream out = new DataOutputStream(socket.getOutputStream());
                    DataInputStream in = new DataInputStream(socket.getInputStream())) {
                out.writeUTF("SMF2");
                out.writeUTF("UPLOAD");
                out.writeUTF(a.welcome.sessionToken());
                out.writeUTF(
                        new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(good));
                out.writeLong(AudioFiles.MAX_BYTES + 1);
                out.flush();
                assertEquals("ERROR", in.readUTF());
                assertTrue(in.readUTF().contains("제한"));
            }
            try (Socket socket = new Socket("127.0.0.1", server.filePort());
                    DataOutputStream out = new DataOutputStream(socket.getOutputStream())) {
                out.writeUTF("SMF2");
                out.writeUTF("UPLOAD");
                out.writeUTF(a.welcome.sessionToken());
                out.writeUTF(
                        new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(good));
                out.writeLong(Files.size(source));
                out.write(new byte[20]);
                out.flush();
            }
            try (FileTransferClient denied =
                    new FileTransferClient(
                            "127.0.0.1",
                            server.filePort(),
                            "not-a-session",
                            temporary.resolve("denied"))) {
                assertThrows(IOException.class, () -> denied.upload(good, source, p -> {}));
            }
            assertEquals(0, database.scalar("SELECT COUNT(*) FROM song_files"));
        }
    }

    @Test
    void sharedPreparationPauseSeekLateJoinAndDuplicatesCountOnce() throws Exception {
        PlaylistItem first = addSongs(1, 30000).get(0);
        try (MusicServer server = new MusicServer("127.0.0.1", 0, store);
                Peer a = new Peer(server, "alice", true);
                Peer b = new Peer(server, "bob", true)) {
            String room = room(a);
            b.client.send(Message.joinRoom(room));
            await(b, m -> m.type().equals("ROOM_JOINED"));
            Message started = start(a, b, room, first);
            assertTrue(started.startAt() > 0);
            assertEquals(1, count(first.song().id()));
            a.client.send(Message.command("PAUSE").inRoom(room));
            await(
                    b,
                    m ->
                            m.type().equals("STATE")
                                    && !m.playing()
                                    && !m.preparing()
                                    && m.revision() > started.revision());
            Message play = Message.command("PLAY").inRoom(room);
            a.client.send(play);
            a.client.send(play);
            await(
                    b,
                    m ->
                            m.type().equals("STATE")
                                    && m.playing()
                                    && m.revision() > started.revision());
            a.client.send(Message.command("SEEK", 5000).inRoom(room));
            await(b, m -> m.type().equals("STATE") && m.position() >= 5000);
            try (Peer late = new Peer(server, "late", true)) {
                late.client.send(Message.joinRoom(room));
                Message state = await(late, m -> m.type().equals("STATE") && m.playing());
                late.files.ensure(first.song(), p -> {});
                assertEquals(first.song().fileHash(), state.track());
            }
            assertEquals(1, count(first.song().id()));
        }
    }

    @Test
    void personalSessionsDoNotChangeRoomAndBothModesContributeToRanking() throws Exception {
        List<PlaylistItem> rows = addSongs(2, 30000);
        try (MusicServer server = new MusicServer("127.0.0.1", 0, store);
                Peer a = new Peer(server, "alice", true);
                Peer b = new Peer(server, "bob", true)) {
            String room = room(a);
            b.client.send(Message.joinRoom(room));
            await(b, m -> m.type().equals("ROOM_JOINED"));
            Message shared = start(a, b, room, rows.get(0));
            a.client.send(Message.item("PERSONAL_PLAY", rows.get(1).song().id(), 0));
            Message personal = await(a, m -> m.type().equals("PERSONAL_SESSION"));
            a.files.ensure(personal.song(), p -> {});
            Message ready =
                    Message.command("PERSONAL_STARTED")
                            .session(personal.playbackSessionId(), false, 0);
            a.client.send(ready);
            a.client.send(ready);
            a.client.send(
                    Message.command("PERSONAL_STARTED")
                            .session(personal.playbackSessionId(), false, 0));
            await(a, m -> m.type().equals("RANKINGS") && m.rankings().size() == 2);
            assertEquals(1, count(rows.get(1).song().id()));
            Message still = await(b, m -> m.type().equals("STATE") && m.playing());
            assertEquals(shared.track(), still.track());
            b.client.send(
                    Message.command("PERSONAL_STARTED")
                            .session(personal.playbackSessionId(), false, 0));
            await(b, m -> m.type().equals("ERROR"));
            a.client.send(Message.chat("개인 재생 중에도 채팅").inRoom(room));
            await(b, m -> m.type().equals("CHAT"));
            a.client.send(Message.item("PERSONAL_PLAY", rows.get(1).song().id(), 0));
            Message again = await(a, m -> m.type().equals("PERSONAL_SESSION"));
            assertNotEquals(personal.playbackSessionId(), again.playbackSessionId());
            a.client.send(
                    Message.command("PERSONAL_STARTED")
                            .session(again.playbackSessionId(), false, 0));
            assertEquals(
                    rows.get(1).song().id(),
                    await(
                                    a,
                                    m ->
                                            m.type().equals("RANKINGS")
                                                    && m.rankings().get(0).playCount() == 2)
                            .rankings()
                            .get(0)
                            .songId());
        }
    }

    @Test
    void savesSharedListsAndSharesPersonalListsThroughServer() throws Exception {
        List<PlaylistItem> rows = addSongs(2, 30000);
        try (MusicServer server = new MusicServer("127.0.0.1", 0, store);
                Peer a = new Peer(server, "alice", true);
                Peer b = new Peer(server, "bob", true)) {
            String room = room(a);
            b.client.send(Message.joinRoom(room));
            await(b, m -> m.type().equals("ROOM_JOINED"));
            a.client.send(Message.personalCommand("SAVE_SHARED", 0, 0, 0, "함께 들은 음악").inRoom(room));
            Message own =
                    await(a, m -> m.type().equals("PERSONAL_ITEMS") && m.playlist().size() == 2);
            long id = own.playlistId();
            assertEquals(2, store.personal(a.welcome.user().id(), id).size());
            b.client.send(Message.command("PERSONAL_ITEMS").collection(id));
            await(b, m -> m.type().equals("ERROR"));
            a.client.send(Message.command("SHARE_COLLECTION").collection(id).inRoom(room));
            Message pending = await(b, m -> m.type().equals("STATE") && m.preparing());
            assertEquals(rows.get(0).song().fileHash(), pending.track());
        }
    }

    @Test
    void autoNextWaitsForFilesAndDuplicateNextDoesNotSkipTwoSongs() throws Exception {
        Song first = database.song(temporary, 1, 500);
        store.add(first);
        store.add(database.song(temporary, 2, 30000));
        List<PlaylistItem> rows = store.add(database.song(temporary, 3, 30000));
        try (MusicServer server = new MusicServer("127.0.0.1", 0, store);
                Peer a = new Peer(server, "alice", true);
                Peer b = new Peer(server, "bob", true)) {
            String room = room(a);
            b.client.send(Message.joinRoom(room));
            await(b, m -> m.type().equals("ROOM_JOINED"));
            start(a, b, room, rows.get(0));
            Message pending =
                    await(
                            a,
                            m ->
                                    m.type().equals("STATE")
                                            && m.preparing()
                                            && m.track().equals(rows.get(1).song().fileHash()));
            a.client.send(
                    Message.command("READY")
                            .session(pending.playbackSessionId(), false, 0)
                            .inRoom(room));
            b.client.send(
                    Message.command("READY")
                            .session(pending.playbackSessionId(), false, 0)
                            .inRoom(room));
            await(
                    a,
                    m ->
                            m.type().equals("STATE")
                                    && m.playing()
                                    && m.track().equals(rows.get(1).song().fileHash()));
            assertEquals(1, count(rows.get(1).song().id()));
            Message next = Message.command("NEXT").inRoom(room);
            a.client.send(next);
            a.client.send(next);
            Message third =
                    await(
                            a,
                            m ->
                                    m.type().equals("STATE")
                                            && m.preparing()
                                            && m.track().equals(rows.get(2).song().fileHash()));
            a.client.send(
                    Message.command("READY")
                            .session(third.playbackSessionId(), false, 0)
                            .inRoom(room));
            b.client.send(
                    Message.command("READY")
                            .session(third.playbackSessionId(), false, 0)
                            .inRoom(room));
            await(
                    a,
                    m ->
                            m.type().equals("STATE")
                                    && m.playing()
                                    && m.track().equals(rows.get(2).song().fileHash()));
            assertEquals(1, count(first.id()));
            assertEquals(1, count(rows.get(2).song().id()));
        }
    }

    @Test
    void concurrentEditsKeepUniqueSongsAndContiguousOrder() throws Exception {
        List<Song> songs = new ArrayList<>();
        for (int i = 1; i <= 9; i++) songs.add(database.song(temporary, i, 1000));
        UserInfo user = store.register("concurrent", "TestPassword9!", "동시 수정");
        long list = store.createCollection(user.id(), "동시 목록");
        ExecutorService pool = Executors.newFixedThreadPool(6);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < 18; i++) {
                Song song = songs.get(i % 9);
                futures.add(
                        pool.submit(() -> {
                            try {
                                store.add(song);
                                store.addPersonal(user.id(), list, List.of(song.id()));
                            } catch (Exception e) {
                                throw new RuntimeException(e);
                            }
                        }));
            }
            for (Future<?> f : futures) f.get();
        } finally {
            pool.shutdownNow();
        }
        assertEquals(9, store.playlist().size());
        assertEquals(9, store.personal(user.id(), list).size());
        for (int i = 0; i < 9; i++) {
            assertEquals(i, store.playlist().get(i).position());
            assertEquals(i, store.personal(user.id(), list).get(i).position());
        }
    }

    @Test
    void dragReorderRollsBackOnSqlFailureAndChatSurvivesDbError() throws Exception {
        List<PlaylistItem> rows = addSongs(3, 30000);
        store.moveTo(rows.get(0).id(), rows.get(2).id());
        assertEquals(rows.get(0).id(), store.playlist().get(2).id());
        List<PlaylistItem> before = store.playlist();
        database.sql(
                "CREATE TRIGGER fail_order BEFORE UPDATE ON room_playlist_items FOR EACH ROW SIGNAL"
                        + " SQLSTATE '45000' SET MESSAGE_TEXT='rollback test'");
        try (MusicServer server = new MusicServer("127.0.0.1", 0, store);
                Peer a = new Peer(server, "alice", true)) {
            String room = room(a);
            var current = store.rooms().playlist(room);
            a.client.send(Message.reorder(current.get(0).id(), current.get(1).id()).inRoom(room));
            assertTrue(await(a, m -> m.type().equals("ERROR")).text().contains("DB"));
            assertEquals(current, store.rooms().playlist(room));
            assertEquals(before, store.playlist());
            a.client.send(Message.chat("DB 오류 뒤 채팅").inRoom(room));
            await(a, m -> m.type().equals("CHAT"));
        } finally {
            database.sql("DROP TRIGGER fail_order");
        }
        assertThrows(
                IOException.class,
                () ->
                        new MusicServer(
                                "127.0.0.1",
                                0,
                                new JdbcMusicStore(
                                        new DBConnection(
                                                "jdbc:mysql://127.0.0.1:1/syncmusic_test",
                                                "unused",
                                                ""))));
    }

    @Test
    void ranksTenWithStableTiesAndKeepsHistoryWhenPlaylistEntryIsDeleted() throws Exception {
        UserInfo user = store.register("ranking_user", "TestPassword9!", "순위");
        for (int i = 1; i <= 12; i++) {
            Song song = database.song(temporary, i, 500);
            store.add(song);
            String token = UUID.randomUUID().toString();
            store.record(song.id(), token);
            store.record(song.id(), token);
        }
        List<RankingItem> ranking = store.rankings();
        assertEquals(10, ranking.size());
        for (int i = 0; i < 10; i++) {
            assertEquals(1, ranking.get(i).playCount());
            assertNotNull(ranking.get(i).artist());
            if (i > 0) assertTrue(ranking.get(i).songId() > ranking.get(i - 1).songId());
        }
        long winner = ranking.get(4).songId();
        store.recordPersonal(user.id(), winner, UUID.randomUUID().toString());
        assertEquals(winner, store.rankings().get(0).songId());
        store.remove(
                store.playlist().stream()
                        .filter(p -> p.song().id() == winner)
                        .findFirst()
                        .orElseThrow()
                        .id());
        assertEquals(2, new JdbcMusicStore(database.db).rankings().get(0).playCount());
    }
}
