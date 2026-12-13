package syncmusic;

import syncmusic.db.*;
import syncmusic.model.*;

import java.io.*;
import java.nio.file.*;
import java.sql.*;
import java.util.*;

import javax.sound.sampled.*;

final class TestDatabase {
    final DBConnection db;
    final JdbcMusicStore store;

    TestDatabase() throws Exception {
        String url = System.getenv("SYNCMUSIC_TEST_DB_URL");
        if (url == null || !url.matches("jdbc:mysql://[^/]+/syncmusic_test(?:\\?.*)?"))
            throw new IllegalStateException("별도 syncmusic_test DB만 테스트할 수 있습니다.");
        db =
                new DBConnection(
                        url,
                        System.getenv().getOrDefault("SYNCMUSIC_TEST_DB_USER", "root"),
                        System.getenv().getOrDefault("SYNCMUSIC_TEST_DB_PASSWORD", ""));
        store = new JdbcMusicStore(db);
        syncmusic.infrastructure.database.Migrations.migrate(db, true);
    }

    void reset() throws Exception {
        try (Connection c = db.open()) {
            for (String table :
                    List.of(
                            "play_history",
                            "auth_sessions",
                            "room_playlist_items",
                            "rooms",
                            "server_playlist",
                            "playlist_items",
                            "playlists",
                            "song_files",
                            "songs",
                            "users"))
                try (PreparedStatement s = c.prepareStatement("DELETE FROM " + table)) {
                    s.executeUpdate();
                }
        }
    }

    static Path wav(Path dir, int number, int millis) throws Exception {
        Files.createDirectories(dir);
        Path file = dir.resolve("밤의 음악 " + number + ".wav");
        int frames = Math.toIntExact(44100L * millis / 1000);
        byte[] data = new byte[frames * 2];
        data[0] = (byte) number;
        try (AudioInputStream in =
                new AudioInputStream(
                        new ByteArrayInputStream(data),
                        new AudioFormat(44100, 16, 1, true, false),
                        frames)) {
            AudioSystem.write(in, AudioFileFormat.Type.WAVE, file.toFile());
        }
        return file;
    }

    static Song metadata(Path path, int millis) throws Exception {
        LocalTrack track = LocalTrack.read(path);
        return new Song(
                0,
                path.getFileName().toString(),
                "테스트 가수",
                path.getFileName().toString(),
                track.hash(),
                millis);
    }

    Song song(Path dir, int number, int millis) throws Exception {
        Path path = wav(dir, number, millis);
        return store.upload(metadata(path, millis), path, Files.size(path), "audio/wav");
    }

    long scalar(String sql) throws Exception {
        try (Connection c = db.open();
                PreparedStatement s = c.prepareStatement(sql);
                ResultSet r = s.executeQuery()) {
            r.next();
            return r.getLong(1);
        }
    }

    void sql(String sql) throws Exception {
        try (Connection c = db.open();
                PreparedStatement s = c.prepareStatement(sql)) {
            s.executeUpdate();
        }
    }
}
