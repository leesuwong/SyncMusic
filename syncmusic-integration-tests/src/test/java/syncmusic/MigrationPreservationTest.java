package syncmusic;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import syncmusic.db.DBConnection;
import syncmusic.infrastructure.database.Migrations;

import java.nio.charset.StandardCharsets;
import java.util.*;

@EnabledIfSystemProperty(named = "syncmusic.mysql", matches = "true")
class MigrationPreservationTest {
    @Test
    @Timeout(45)
    void baselinePreservesLegacyAccountsBlobsListsAndHistory() throws Exception {
        String url = System.getenv("SYNCMUSIC_TEST_DB_URL");
        if (url == null || !url.matches("jdbc:mysql://[^/]+/syncmusic_test(?:\\?.*)?"))
            throw new IllegalStateException("Isolated syncmusic_test URL required");
        String schema = "syncmusic_migration_test_" + UUID.randomUUID().toString().replace("-", "");
        String user = System.getenv().getOrDefault("SYNCMUSIC_TEST_DB_USER", "root");
        String password = System.getenv().getOrDefault("SYNCMUSIC_TEST_DB_PASSWORD", "");
        try (var admin = new DBConnection(url, user, password)) {
            try (var c = admin.open();
                    var s = c.createStatement()) {
                s.executeUpdate("CREATE DATABASE `" + schema + "` CHARACTER SET utf8mb4");
            }
            try (var db =
                    new DBConnection(
                            url.replace("/syncmusic_test", "/" + schema), user, password)) {
                String legacy;
                try (var input =
                        getClass().getResourceAsStream("/db/migration/V1__existing_schema.sql")) {
                    legacy = new String(input.readAllBytes(), StandardCharsets.UTF_8);
                }
                try (var c = db.open();
                        var s = c.createStatement()) {
                    for (String statement : legacy.split(";"))
                        if (!statement.isBlank()) s.execute(statement);
                    s.executeUpdate(
                            "INSERT INTO users(id,username,password_hash,nickname)"
                                    + " VALUES(1,'legacy','preserve-this-hash','기존 사용자')");
                    s.executeUpdate(
                            "INSERT INTO songs(id,title,file_name,file_hash,duration_ms,file_size)"
                                    + " VALUES(1,'기존 곡','song.wav',REPEAT('a',64),1000,4)");
                    s.executeUpdate("INSERT INTO song_files VALUES(1,UNHEX('001122FF'))");
                    s.executeUpdate("INSERT INTO playlists(id,user_id,name) VALUES(1,1,'기존 목록')");
                    s.executeUpdate(
                            "INSERT INTO playlist_items(playlist_id,song_id,position)"
                                    + " VALUES(1,1,0)");
                    s.executeUpdate("INSERT INTO server_playlist(song_id,position) VALUES(1,0)");
                    s.executeUpdate(
                            "INSERT INTO"
                                + " play_history(song_id,user_id,playback_type,playback_session_id)"
                                + " VALUES(1,1,'PERSONAL','00000000-0000-0000-0000-000000000001')");
                }
                Migrations.migrate(db, true);
                Migrations.migrate(db, true);
                Migrations.validate(db);
                try (var c = db.open();
                        var s = c.createStatement()) {
                    for (String table :
                            List.of(
                                    "users",
                                    "songs",
                                    "song_files",
                                    "playlists",
                                    "playlist_items",
                                    "server_playlist",
                                    "play_history",
                                    "room_playlist_items"))
                        try (var rows = s.executeQuery("SELECT COUNT(*) FROM " + table)) {
                            rows.next();
                            assertEquals(1, rows.getInt(1), table);
                        }
                    try (var rows = s.executeQuery("SELECT HEX(file_data) FROM song_files")) {
                        rows.next();
                        assertEquals("001122FF", rows.getString(1));
                    }
                    try (var rows = s.executeQuery("SELECT password_hash FROM users")) {
                        rows.next();
                        assertEquals("preserve-this-hash", rows.getString(1));
                    }
                }
            } finally {
                if (!schema.matches("syncmusic_migration_test_[a-f0-9]{32}"))
                    throw new IllegalStateException("Unsafe cleanup schema");
                try (var c = admin.open();
                        var s = c.createStatement()) {
                    s.executeUpdate("DROP DATABASE `" + schema + "`");
                }
            }
        }
    }
}
