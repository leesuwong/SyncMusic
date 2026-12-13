package syncmusic.db;

import syncmusic.model.*;

import java.sql.*;
import java.util.*;

public final class PlayHistoryDAO implements syncmusic.repository.RankingRepository {
    private final DBConnection db;

    public PlayHistoryDAO(DBConnection db) {
        this.db = db;
    }

    public void record(long songId, String token) throws SQLException {
        record(songId, token, null, "SHARED");
    }

    public void record(long songId, String token, Long user, String type) throws SQLException {
        record(songId, token, user, type, null);
    }

    public void record(long songId, String token, Long user, String type, String room)
            throws SQLException {
        try (Connection c = db.open();
                PreparedStatement s =
                        c.prepareStatement(
                                "INSERT INTO"
                                    + " play_history(song_id,playback_session_id,user_id,playback_type,room_id)"
                                    + " VALUES(?,?,?,?,?) ON DUPLICATE KEY UPDATE"
                                    + " playback_session_id=playback_session_id")) {
            s.setLong(1, songId);
            s.setString(2, token);
            if (user == null) s.setNull(3, Types.BIGINT);
            else s.setLong(3, user);
            s.setString(4, type);
            s.setString(5, room);
            s.executeUpdate();
        }
    }

    public List<RankingItem> top10() throws SQLException {
        return top10(ChartPeriod.ALL, java.time.Instant.now());
    }

    public List<RankingItem> top10(ChartPeriod period, java.time.Instant now) throws SQLException {
        String sql =
                "SELECT "
                        + SongDAO.COLUMNS
                        + ",COUNT(*) AS plays FROM play_history h JOIN songs s ON s.id=h.song_id"
                        + " WHERE h.played_at>=? AND h.played_at<=? GROUP BY s.id ORDER BY plays"
                        + " DESC,s.id ASC LIMIT 10";
        List<RankingItem> result = new ArrayList<>();
        try (Connection c = db.open();
                PreparedStatement s = c.prepareStatement(sql)) {
            Calendar utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
            s.setTimestamp(1, Timestamp.from(period.start(now)), utc);
            s.setTimestamp(2, Timestamp.from(now), utc);
            try (ResultSet r = s.executeQuery()) {
                while (r.next()) {
                    var song = SongDAO.read(r);
                    result.add(
                            new RankingItem(
                                    result.size() + 1,
                                    song.id(),
                                    song.title(),
                                    r.getLong("plays"),
                                    song.artist(),
                                    song));
                }
            }
        }
        return List.copyOf(result);
    }

    public List<Song> recent(long user) throws SQLException {
        String sql =
                "SELECT "
                        + SongDAO.COLUMNS
                        + " FROM songs s JOIN (SELECT song_id,MAX(played_at) AS latest FROM"
                        + " play_history WHERE user_id=? AND playback_type='PERSONAL' GROUP BY"
                        + " song_id ORDER BY latest DESC,song_id DESC LIMIT 6) recent ON"
                        + " recent.song_id=s.id ORDER BY recent.latest DESC,s.id DESC";
        try (var c = db.open();
                var s = c.prepareStatement(sql)) {
            s.setLong(1, user);
            try (var r = s.executeQuery()) {
                List<Song> result = new ArrayList<>();
                while (r.next()) result.add(SongDAO.read(r));
                return List.copyOf(result);
            }
        }
    }
}
