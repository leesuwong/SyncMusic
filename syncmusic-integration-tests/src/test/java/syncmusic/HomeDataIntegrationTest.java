package syncmusic;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

import syncmusic.model.*;

import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Predicate;

@EnabledIfSystemProperty(named = "syncmusic.mysql", matches = "true")
class HomeDataIntegrationTest {
    @TempDir Path directory;

    @Test
    @Timeout(40)
    void homeUsesAuthenticatedRecentSixAndExistingPeriodCharts() throws Exception {
        var db = new TestDatabase();
        db.reset();
        try {
            var a = db.store.register("home_alpha", "TestPassword9!", "홈 검사 A");
            var b = db.store.register("home_beta", "TestPassword9!", "홈 검사 B");
            List<Song> songs = new ArrayList<>();
            Instant now = Instant.now();
            for (int i = 0; i < 9; i++) songs.add(db.song(directory, 200 + i, 250));
            for (int i = 0; i < 8; i++)
                record(db, a.id(), songs.get(i).id(), now.minusSeconds(20 - i));
            record(db, b.id(), songs.get(8).id(), now);
            record(db, a.id(), songs.get(0).id(), ChartPeriod.WEEK.start(now).minusSeconds(1));
            record(db, a.id(), songs.get(1).id(), ChartPeriod.WEEK.start(now).plusSeconds(1));
            // Java 17: explicit reversed list, independent of JDBC ordering.
            List<Long> ids = new ArrayList<>();
            for (int i = 7; i >= 2; i--) ids.add(songs.get(i).id());
            assertEquals(ids, db.store.recent(a.id()).stream().map(Song::id).toList());
            BlockingQueue<Message> inbox = new LinkedBlockingQueue<>();
            try (var server = new MusicServer("127.0.0.1", 0, db.store);
                    var client =
                            new MusicClient(
                                    "127.0.0.1",
                                    server.port(),
                                    Message.auth(false, "home_alpha", "TestPassword9!", null),
                                    inbox::add,
                                    s -> {})) {
                await(inbox, m -> m.type().equals("WELCOME"));
                client.send(Message.command("HOME"));
                var home = await(inbox, m -> m.type().equals("HOME"));
                assertEquals(ids, home.playlist().stream().map(i -> i.song().id()).toList());
                assertFalse(
                        home.playlist().stream().anyMatch(i -> i.song().id() == songs.get(8).id()));
                for (var period : ChartPeriod.values()) {
                    client.send(Message.notice("RANKINGS", null, period.name()));
                    var response =
                            await(
                                    inbox,
                                    m ->
                                            m.type().equals("RANKINGS")
                                                    && period.name().equals(m.name()));
                    assertEquals(db.store.rankings(period), response.rankings());
                    long expectedCount =
                            period == ChartPeriod.ALL
                                    ? 11
                                    : period == ChartPeriod.WEEK
                                            ? 10
                                            : ChartPeriod.WEEK
                                                            .start(now)
                                                            .equals(ChartPeriod.DAY.start(now))
                                                    ? 10
                                                    : 9;
                    assertEquals(
                            expectedCount,
                            response.rankings().stream().mapToLong(RankingItem::playCount).sum());
                }
            }
            assertEquals(
                    List.of(songs.get(8).id()),
                    db.store.recent(b.id()).stream().map(Song::id).toList());
        } finally {
            db.db.close();
        }
    }

    private static void record(TestDatabase db, long user, long song, Instant at) throws Exception {
        String token = UUID.randomUUID().toString();
        db.store.recordPersonal(user, song, token);
        try (var c = db.db.open();
                var s =
                        c.prepareStatement(
                                "UPDATE play_history SET played_at=? WHERE"
                                        + " playback_session_id=?")) {
            s.setTimestamp(1, Timestamp.from(at));
            s.setString(2, token);
            s.executeUpdate();
        }
        db.store.invalidateCharts();
    }

    private static Message await(BlockingQueue<Message> q, Predicate<Message> predicate)
            throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        while (System.nanoTime() < deadline) {
            Message m = q.poll(100, TimeUnit.MILLISECONDS);
            if (m != null && predicate.test(m)) return m;
        }
        throw new AssertionError("Home reply timeout");
    }
}
