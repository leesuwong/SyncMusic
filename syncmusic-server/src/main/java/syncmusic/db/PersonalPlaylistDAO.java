package syncmusic.db;

import syncmusic.model.*;

import java.sql.*;
import java.util.*;

/** 모든 읽기/수정에서 로그인한 user_id로 소유권을 확인합니다. */
public final class PersonalPlaylistDAO {
    private final DBConnection db;

    public PersonalPlaylistDAO(DBConnection db) {
        this.db = db;
    }

    public List<UserPlaylist> list(long user) throws SQLException {
        List<UserPlaylist> result = new ArrayList<>();
        try (Connection c = db.open();
                PreparedStatement s =
                        c.prepareStatement(
                                "SELECT p.id,p.name,COUNT(i.id) AS total FROM playlists p LEFT JOIN"
                                    + " playlist_items i ON i.playlist_id=p.id WHERE p.user_id=?"
                                    + " GROUP BY p.id,p.name ORDER BY p.id")) {
            s.setLong(1, user);
            try (ResultSet r = s.executeQuery()) {
                while (r.next())
                    result.add(
                            new UserPlaylist(
                                    r.getLong("id"), r.getString("name"), r.getInt("total")));
            }
        }
        return result;
    }

    private void owner(Connection c, long user, long id, boolean lock) throws SQLException {
        try (PreparedStatement s =
                c.prepareStatement(
                        "SELECT id FROM playlists WHERE id=? AND user_id=?"
                                + (lock ? " FOR UPDATE" : ""))) {
            s.setLong(1, id);
            s.setLong(2, user);
            try (ResultSet r = s.executeQuery()) {
                if (!r.next()) throw new IllegalArgumentException("내 플레이리스트에만 접근할 수 있습니다.");
            }
        }
    }

    private List<PlaylistItem> rows(Connection c, long id) throws SQLException {
        List<PlaylistItem> result = new ArrayList<>();
        try (PreparedStatement s =
                c.prepareStatement(
                        "SELECT i.id,i.position,"
                                + SongDAO.COLUMNS
                                + " FROM playlist_items i JOIN songs s ON s.id=i.song_id WHERE"
                                + " i.playlist_id=? ORDER BY i.position,i.id")) {
            s.setLong(1, id);
            try (ResultSet r = s.executeQuery()) {
                while (r.next())
                    result.add(
                            new PlaylistItem(
                                    r.getLong("id"), SongDAO.read(r), r.getInt("position")));
            }
        }
        return result;
    }

    public List<PlaylistItem> items(long user, long id) throws SQLException {
        try (Connection c = db.open()) {
            owner(c, user, id, false);
            return rows(c, id);
        }
    }

    private static void validName(String name) {
        if (name == null || name.isBlank() || !name.matches("[^\\p{Cntrl}]{1,60}"))
            throw new IllegalArgumentException("플레이리스트 이름은 1~60자입니다.");
    }

    public long create(long user, String name) throws SQLException {
        validName(name);
        try (Connection c = db.open();
                PreparedStatement s =
                        c.prepareStatement(
                                "INSERT INTO playlists(user_id,name) VALUES(?,?)",
                                Statement.RETURN_GENERATED_KEYS)) {
            s.setLong(1, user);
            s.setString(2, name.strip());
            s.executeUpdate();
            try (ResultSet r = s.getGeneratedKeys()) {
                r.next();
                return r.getLong(1);
            }
        } catch (SQLException e) {
            if (e.getErrorCode() == 1062)
                throw new IllegalArgumentException("같은 이름의 플레이리스트가 있습니다.");
            throw e;
        }
    }

    @FunctionalInterface
    private interface Edit {
        void apply(Connection c, List<PlaylistItem> before) throws SQLException;
    }

    private List<PlaylistItem> edit(long user, long id, Edit action) throws SQLException {
        try (Connection c = db.open()) {
            c.setAutoCommit(false);
            try {
                owner(c, user, id, true);
                action.apply(c, rows(c, id));
                List<PlaylistItem> after = rows(c, id);
                c.commit();
                return after;
            } catch (SQLException | RuntimeException e) {
                try {
                    c.rollback();
                } catch (SQLException rollback) {
                    e.addSuppressed(rollback);
                }
                throw e;
            }
        }
    }

    public void rename(long user, long id, String name) throws SQLException {
        validName(name);
        try {
            edit(
                    user,
                    id,
                    (c, b) -> {
                        try (PreparedStatement s =
                                c.prepareStatement("UPDATE playlists SET name=? WHERE id=?")) {
                            s.setString(1, name.strip());
                            s.setLong(2, id);
                            s.executeUpdate();
                        }
                    });
        } catch (SQLException e) {
            if (e.getErrorCode() == 1062)
                throw new IllegalArgumentException("같은 이름의 플레이리스트가 있습니다.");
            throw e;
        }
    }

    public void delete(long user, long id) throws SQLException {
        edit(
                user,
                id,
                (c, b) -> {
                    try (PreparedStatement s =
                            c.prepareStatement("DELETE FROM playlists WHERE id=?")) {
                        s.setLong(1, id);
                        s.executeUpdate();
                    }
                });
    }

    public List<PlaylistItem> add(long user, long id, List<Long> songs) throws SQLException {
        return edit(
                user,
                id,
                (c, b) -> {
                    Set<Long> included = new HashSet<>();
                    b.forEach(i -> included.add(i.song().id()));
                    int position = b.size();
                    try (PreparedStatement s =
                            c.prepareStatement(
                                    "INSERT INTO playlist_items(playlist_id,song_id,position)"
                                            + " VALUES(?,?,?)")) {
                        for (long songId : songs) {
                            if (!included.add(songId)) continue;
                            if (position >= 100)
                                throw new IllegalArgumentException("플레이리스트에는 최대 100곡을 담을 수 있습니다.");
                            if (!new SongDAO().find(c, songId).available())
                                throw new IllegalArgumentException("음악 파일을 먼저 등록하세요.");
                            s.setLong(1, id);
                            s.setLong(2, songId);
                            s.setInt(3, position++);
                            s.addBatch();
                        }
                        s.executeBatch();
                    }
                });
    }

    private void order(Connection c, List<PlaylistItem> rows) throws SQLException {
        try (PreparedStatement s =
                c.prepareStatement("UPDATE playlist_items SET position=? WHERE id=?")) {
            for (int i = 0; i < rows.size(); i++) {
                s.setInt(1, i);
                s.setLong(2, rows.get(i).id());
                s.addBatch();
            }
            s.executeBatch();
        }
    }

    public List<PlaylistItem> remove(long user, long id, long item) throws SQLException {
        return edit(
                user,
                id,
                (c, b) -> {
                    try (PreparedStatement s =
                            c.prepareStatement(
                                    "DELETE FROM playlist_items WHERE id=? AND playlist_id=?")) {
                        s.setLong(1, item);
                        s.setLong(2, id);
                        s.executeUpdate();
                    }
                    order(c, b.stream().filter(i -> i.id() != item).toList());
                });
    }

    public List<PlaylistItem> moveTo(long user, long id, long item, long target)
            throws SQLException {
        return edit(
                user,
                id,
                (c, b) -> {
                    List<PlaylistItem> rows = new ArrayList<>(b);
                    int from = -1, to = target == 0 ? rows.size() - 1 : -1;
                    for (int i = 0; i < rows.size(); i++) {
                        if (rows.get(i).id() == item) from = i;
                        if (rows.get(i).id() == target) to = i;
                    }
                    if (from < 0 || to < 0)
                        throw new IllegalArgumentException("곡 목록이 변경됐어요. 다시 이동하세요.");
                    rows.add(to, rows.remove(from));
                    order(c, rows);
                });
    }
}
