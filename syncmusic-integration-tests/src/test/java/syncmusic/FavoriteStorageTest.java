package syncmusic;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

import syncmusic.db.FavoriteDAO;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;

@EnabledIfSystemProperty(named = "syncmusic.mysql", matches = "true")
class FavoriteStorageTest {
    @TempDir Path directory;

    @Test
    @Timeout(30)
    void reusesExistingCollectionAndSerializesDesiredState() throws Exception {
        var db = new TestDatabase();
        db.reset();
        var workers = Executors.newFixedThreadPool(4);
        try {
            var a = db.store.register("favorite_a", "TestPassword9!", "A");
            var b = db.store.register("favorite_b", "TestPassword9!", "B");
            var song = db.song(directory, 88, 250);
            var existing =
                    db.store.collections(a.id()).stream()
                            .filter(v -> v.name().equals("좋아하는 곡"))
                            .findFirst()
                            .orElseThrow()
                            .id();
            db.store.addPersonal(a.id(), existing, List.of(song.id()));
            var dao = new FavoriteDAO(db.db);
            long created = dao.list(a.id()).get(0).addedAt();
            List<Callable<Void>> tasks = new ArrayList<>();
            for (int i = 0; i < 16; i++)
                tasks.add(() -> {
                    dao.set(a.id(), song.id(), true);
                    return null;
                });
            for (var result : workers.invokeAll(tasks)) result.get();
            assertEquals(1, dao.list(a.id()).size());
            assertEquals(created, dao.list(a.id()).get(0).addedAt());
            assertTrue(dao.list(b.id()).isEmpty());
            dao.set(b.id(), song.id(), true);
            dao.set(a.id(), song.id(), false);
            dao.set(a.id(), song.id(), false);
            assertTrue(dao.list(a.id()).isEmpty());
            assertEquals(1, new FavoriteDAO(db.db).list(b.id()).size());
            assertEquals(
                    existing,
                    db.store.collections(a.id()).stream()
                            .filter(v -> v.name().equals("좋아하는 곡"))
                            .findFirst()
                            .orElseThrow()
                            .id());
            assertThrows(IllegalArgumentException.class, () -> dao.set(-1, song.id(), true));
            assertEquals(0, db.scalar("SELECT COUNT(*) FROM play_history"));
        } finally {
            workers.shutdownNow();
            db.db.close();
        }
    }
}
