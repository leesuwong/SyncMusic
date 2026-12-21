package syncmusic.infrastructure.database;

import org.flywaydb.core.Flyway;

import syncmusic.db.DBConnection;

import java.sql.*;
import java.util.*;

public final class Migrations {
    private Migrations() {}

    public static void migrate(DBConnection db, boolean baselineExisting) throws SQLException {
        var flyway =
                Flyway.configure()
                        .dataSource(db.dataSource())
                        .locations("classpath:db/migration")
                        .cleanDisabled(true)
                        .baselineVersion("1")
                        .validateMigrationNaming(true)
                        .load();
        if (baselineExisting) {
            try (var c = db.open();
                    var s =
                            c.prepareStatement(
                                    "SELECT table_name FROM information_schema.tables WHERE"
                                            + " table_schema=DATABASE()");
                    var r = s.executeQuery()) {
                Set<String> tables = new HashSet<>();
                while (r.next()) tables.add(r.getString(1));
                if (!tables.contains("flyway_schema_history") && !tables.isEmpty()) {
                    if (!tables.containsAll(
                            Set.of(
                                    "users",
                                    "songs",
                                    "song_files",
                                    "playlists",
                                    "playlist_items",
                                    "server_playlist",
                                    "play_history",
                                    "playlist_lock")))
                        throw new SQLException("기존 SyncMusic 스키마인지 확인하세요. 자동 baseline을 중단합니다.");
                    try (var check =
                            c.prepareStatement("SELECT source,external_id FROM songs LIMIT 0")) {
                        check.executeQuery().close();
                    }
                    flyway.baseline();
                }
            }
        }
        flyway.migrate();
        flyway.validate();
    }

    public static void validate(DBConnection db) throws SQLException {
        try {
            var flyway =
                    Flyway.configure()
                            .dataSource(db.dataSource())
                            .locations("classpath:db/migration")
                            .cleanDisabled(true)
                            .load();
            flyway.validate();
            if (flyway.info().pending().length > 0)
                throw new SQLException("DB 마이그레이션이 필요합니다. 백업 후 migrate-db.cmd를 실행하세요.");
        } catch (org.flywaydb.core.api.FlywayException e) {
            throw new SQLException(
                    "DB 버전을 확인하세요. 백업 후 기존 DB는 migrate-db.cmd --baseline-existing로 업그레이드합니다.", e);
        }
    }
}
