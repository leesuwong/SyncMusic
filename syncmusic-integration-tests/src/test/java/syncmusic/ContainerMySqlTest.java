package syncmusic;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.*;

import syncmusic.db.*;
import syncmusic.infrastructure.database.Migrations;

import java.util.List;

/** Opt-in Docker test; the normal MySQL suite uses a separate real syncmusic_test database. */
@Testcontainers
@EnabledIfSystemProperty(named = "syncmusic.containers", matches = "true")
class ContainerMySqlTest {
    @Container
    static final MySQLContainer<?> MYSQL =
            new MySQLContainer<>("mysql:8.4")
                    .withDatabaseName("syncmusic_test")
                    .withUsername("test")
                    .withPassword("temporary-test-only");

    @Test
    void freshFlywaySchemaAndRoomRestartKeepData() throws Exception {
        try (var db =
                new DBConnection(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())) {
            Migrations.migrate(db, false);
            Migrations.validate(db);
            var store = new JdbcMusicStore(db);
            var user = store.register("container_user", "TestPassword9!", "컨테이너");
            var room = store.rooms().create("컨테이너 방", user.id());
            var song =
                    new syncmusic.model.Song(
                            0, "metadata", "artist", "song.wav", "a".repeat(64), 1000);
            store.rooms().add(room.id(), List.of(song), user.id());
            try (var server = new MusicServer("127.0.0.1", 0, store)) {
                assertTrue(server.port() > 0);
            }
            try (var server = new MusicServer("127.0.0.1", 0, new JdbcMusicStore(db))) {
                assertEquals(1, store.rooms().playlist(room.id()).size());
                assertEquals(user, store.login("container_user", "TestPassword9!"));
            }
            assertThrows(
                    java.sql.SQLException.class,
                    () -> {
                        try (var c = db.open();
                                var s =
                                        c.prepareStatement(
                                                "INSERT INTO"
                                                    + " room_playlist_items(room_id,song_id,position)"
                                                    + " VALUES(?,999999,0)")) {
                            s.setString(1, room.id());
                            s.executeUpdate();
                        }
                    });
        }
    }
}
