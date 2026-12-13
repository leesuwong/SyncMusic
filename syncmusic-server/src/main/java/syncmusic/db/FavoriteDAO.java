package syncmusic.db;

import syncmusic.model.FavoriteEntry;

import java.sql.*;
import java.util.*;

/** Reuses the existing owned collection and its unique (playlist_id, song_id) constraint. */
public final class FavoriteDAO {
    private final DBConnection db;

    public FavoriteDAO(DBConnection db) {
        this.db = db;
    }

    public List<FavoriteEntry> list(long user) throws SQLException {
        try (var c = db.open()) {
            return list(c, user);
        }
    }

    private List<FavoriteEntry> list(Connection c, long user) throws SQLException {
        try (var s =
                c.prepareStatement(
                        "SELECT i.added_at,"
                                + SongDAO.COLUMNS
                                + " FROM playlists p JOIN playlist_items i ON i.playlist_id=p.id"
                                + " JOIN songs s ON s.id=i.song_id WHERE p.user_id=? AND p.name=?"
                                + " ORDER BY i.added_at DESC,i.id DESC")) {
            s.setLong(1, user);
            s.setString(2, "좋아하는 곡");
            try (var r = s.executeQuery()) {
                List<FavoriteEntry> result = new ArrayList<>();
                while (r.next())
                    result.add(
                            new FavoriteEntry(
                                    SongDAO.read(r), r.getTimestamp("added_at").getTime()));
                return List.copyOf(result);
            }
        }
    }

    /**
     * Explicit desired state is idempotent; serialize same-account edits before creating a list.
     */
    public List<FavoriteEntry> set(long user, long song, boolean selected) throws SQLException {
        try (var c = db.open()) {
            c.setAutoCommit(false);
            try {
                try (var s = c.prepareStatement("SELECT id FROM users WHERE id=? FOR UPDATE")) {
                    s.setLong(1, user);
                    try (var r = s.executeQuery()) {
                        if (!r.next()) throw new IllegalArgumentException("로그인이 필요합니다.");
                    }
                }
                new SongDAO().find(c, song);
                Long collection = null;
                try (var s =
                        c.prepareStatement(
                                "SELECT id FROM playlists WHERE user_id=? AND name=? FOR UPDATE")) {
                    s.setLong(1, user);
                    s.setString(2, "좋아하는 곡");
                    try (var r = s.executeQuery()) {
                        if (r.next()) collection = r.getLong(1);
                    }
                }
                if (collection == null && selected) {
                    try (var s =
                            c.prepareStatement(
                                    "INSERT INTO playlists(user_id,name) VALUES(?,?)",
                                    Statement.RETURN_GENERATED_KEYS)) {
                        s.setLong(1, user);
                        s.setString(2, "좋아하는 곡");
                        s.executeUpdate();
                        try (var r = s.getGeneratedKeys()) {
                            r.next();
                            collection = r.getLong(1);
                        }
                    }
                }
                if (collection != null) {
                    if (selected) {
                        try (var s =
                                c.prepareStatement(
                                        "INSERT INTO playlist_items(playlist_id,song_id,position)"
                                            + " SELECT ?,?,COALESCE(MAX(position),-1)+1 FROM"
                                            + " playlist_items WHERE playlist_id=? ON DUPLICATE KEY"
                                            + " UPDATE song_id=VALUES(song_id)")) {
                            s.setLong(1, collection);
                            s.setLong(2, song);
                            s.setLong(3, collection);
                            s.executeUpdate();
                        }
                    } else {
                        try (var s =
                                c.prepareStatement(
                                        "DELETE FROM playlist_items WHERE playlist_id=? AND"
                                                + " song_id=?")) {
                            s.setLong(1, collection);
                            s.setLong(2, song);
                            s.executeUpdate();
                        }
                        List<Long> ids = new ArrayList<>();
                        try (var s =
                                c.prepareStatement(
                                        "SELECT id FROM playlist_items WHERE playlist_id=? ORDER BY"
                                                + " position,id")) {
                            s.setLong(1, collection);
                            try (var r = s.executeQuery()) {
                                while (r.next()) ids.add(r.getLong(1));
                            }
                        }
                        try (var s =
                                c.prepareStatement(
                                        "UPDATE playlist_items SET position=? WHERE id=?")) {
                            for (int i = 0; i < ids.size(); i++) {
                                s.setInt(1, i);
                                s.setLong(2, ids.get(i));
                                s.addBatch();
                            }
                            s.executeBatch();
                        }
                    }
                }
                var result = list(c, user);
                c.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            }
        }
    }
}
