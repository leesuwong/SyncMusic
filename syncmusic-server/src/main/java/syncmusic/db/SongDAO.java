package syncmusic.db;

import syncmusic.model.Song;

import java.sql.*;

public final class SongDAO {
    public static Song read(ResultSet r) throws SQLException {
        return new Song(
                r.getLong("song_id"),
                r.getString("title"),
                r.getString("artist"),
                r.getString("file_name"),
                r.getString("file_hash"),
                r.getLong("duration_ms"),
                r.getLong("file_size"),
                r.getString("mime_type"),
                r.getString("source"),
                r.getString("external_id"));
    }

    public static final String COLUMNS =
            "s.id AS"
                + " song_id,s.title,s.artist,s.file_name,s.file_hash,s.duration_ms,s.file_size,s.mime_type,s.source,s.external_id";

    public Song find(Connection c, long id) throws SQLException {
        try (PreparedStatement s =
                c.prepareStatement("SELECT " + COLUMNS + " FROM songs s WHERE s.id=?")) {
            s.setLong(1, id);
            try (ResultSet r = s.executeQuery()) {
                if (!r.next()) throw new IllegalArgumentException("음악을 찾을 수 없습니다.");
                return read(r);
            }
        }
    }

    public long findOrCreate(Connection connection, Song song) throws SQLException {
        song.validate();
        String sql =
                "INSERT INTO songs(title,artist,file_name,file_hash,duration_ms,source,external_id)"
                        + " VALUES(?,?,?,?,?,?,?) ON DUPLICATE KEY UPDATE id=LAST_INSERT_ID(id)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, song.title());
            statement.setString(2, song.artist());
            statement.setString(3, song.fileName());
            statement.setString(4, song.fileHash());
            statement.setLong(5, song.durationMs());
            statement.setString(6, song.online() ? "AUDIUS" : "LOCAL");
            statement.setString(7, song.online() ? song.externalId() : null);
            statement.executeUpdate();
        }
        try (PreparedStatement statement =
                connection.prepareStatement("SELECT id FROM songs WHERE file_hash=?")) {
            statement.setString(1, song.fileHash());
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next()) throw new SQLException("등록된 음악을 찾을 수 없습니다.");
                return rows.getLong(1);
            }
        }
    }
}
