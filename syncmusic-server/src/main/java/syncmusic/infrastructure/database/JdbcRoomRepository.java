package syncmusic.infrastructure.database;

import syncmusic.db.*;
import syncmusic.model.*;
import syncmusic.repository.RoomRepository;

import java.sql.*;
import java.util.*;

public final class JdbcRoomRepository implements RoomRepository {
    private final DBConnection db;

    public JdbcRoomRepository(DBConnection db) {
        this.db = db;
    }

    public List<RoomRecord> all() throws SQLException {
        try (var c = db.open();
                var s =
                        c.prepareStatement(
                                "SELECT"
                                    + " r.id,r.name,r.owner_user_id,u.nickname,r.control_mode,r.shuffle,r.repeat_mode,r.revision"
                                    + " FROM rooms r LEFT JOIN users u ON u.id=r.owner_user_id"
                                    + " ORDER BY r.created_at,r.id");
                var rs = s.executeQuery()) {
            List<RoomRecord> result = new ArrayList<>();
            while (rs.next())
                result.add(
                        new RoomRecord(
                                rs.getString(1),
                                rs.getString(2),
                                (Long) rs.getObject(3),
                                rs.getString(4),
                                "ALL".equals(rs.getString(5)),
                                rs.getBoolean(6),
                                rs.getString(7),
                                rs.getLong(8)));
            return List.copyOf(result);
        }
    }

    public RoomRecord create(String name, Long owner) throws SQLException {
        String id = UUID.randomUUID().toString();
        try (var c = db.open();
                var s =
                        c.prepareStatement(
                                "INSERT INTO rooms(id,name,owner_user_id) VALUES(?,?,?)")) {
            s.setString(1, id);
            s.setString(2, name);
            s.setObject(3, owner);
            s.executeUpdate();
        }
        return new RoomRecord(id, name, owner, null, false, false, "OFF", 0);
    }

    public RoomRecord save(RoomRecord room) throws SQLException {
        try (var c = db.open();
                var s =
                        c.prepareStatement(
                                "UPDATE rooms SET"
                                    + " name=?,owner_user_id=?,control_mode=?,shuffle=?,repeat_mode=?,revision=revision+1"
                                    + " WHERE id=? AND revision=?")) {
            s.setString(1, room.name());
            s.setObject(2, room.ownerId());
            s.setString(3, room.everyoneControls() ? "ALL" : "HOST");
            s.setBoolean(4, room.shuffle());
            s.setString(5, room.repeatMode());
            s.setString(6, room.id());
            s.setLong(7, room.revision());
            if (s.executeUpdate() != 1) throw new SQLException("음악방 상태가 변경되었습니다.", "40001");
        }
        return new RoomRecord(
                room.id(),
                room.name(),
                room.ownerId(),
                room.ownerName(),
                room.everyoneControls(),
                room.shuffle(),
                room.repeatMode(),
                room.revision() + 1);
    }

    public void delete(String room) throws SQLException {
        try (var c = db.open();
                var s = c.prepareStatement("DELETE FROM rooms WHERE id=?")) {
            s.setString(1, room);
            s.executeUpdate();
        }
    }

    public List<PlaylistItem> playlist(String room) throws SQLException {
        try (var c = db.open()) {
            return list(c, room);
        }
    }

    @Override
    public java.util.Map<Long, String> contributors(String room) throws SQLException {
        try (var c = db.open();
                var s =
                        c.prepareStatement(
                                "SELECT p.id,u.nickname FROM room_playlist_items p LEFT JOIN users"
                                        + " u ON u.id=p.added_by WHERE p.room_id=?")) {
            s.setString(1, room);
            try (var r = s.executeQuery()) {
                java.util.Map<Long, String> result = new java.util.HashMap<>();
                while (r.next())
                    result.put(
                            r.getLong("id"),
                            java.util.Objects.toString(r.getString("nickname"), "정보 없음"));
                return java.util.Map.copyOf(result);
            }
        }
    }

    private List<PlaylistItem> list(Connection c, String room) throws SQLException {
        try (var s =
                c.prepareStatement(
                        "SELECT p.id,p.position,"
                                + SongDAO.COLUMNS
                                + " FROM room_playlist_items p JOIN songs s ON s.id=p.song_id WHERE"
                                + " p.room_id=? ORDER BY p.position,p.id")) {
            s.setString(1, room);
            try (var r = s.executeQuery()) {
                List<PlaylistItem> result = new ArrayList<>();
                while (r.next())
                    result.add(
                            new PlaylistItem(
                                    r.getLong("id"), SongDAO.read(r), r.getInt("position")));
                return List.copyOf(result);
            }
        }
    }

    @FunctionalInterface
    private interface Edit {
        void run(Connection c, List<PlaylistItem> before) throws SQLException;
    }

    private List<PlaylistItem> edit(String room, Edit action) throws SQLException {
        try (var c = db.open()) {
            c.setAutoCommit(false);
            try {
                try (var s = c.prepareStatement("SELECT id FROM rooms WHERE id=? FOR UPDATE")) {
                    s.setString(1, room);
                    try (var r = s.executeQuery()) {
                        if (!r.next()) throw new IllegalArgumentException("삭제된 음악방입니다.");
                    }
                }
                action.run(c, list(c, room));
                List<PlaylistItem> result = list(c, room);
                c.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            }
        }
    }

    public List<PlaylistItem> add(String room, List<Song> songs, Long user) throws SQLException {
        return edit(
                room,
                (c, before) -> {
                    Set<Long> existing = new HashSet<>();
                    before.forEach(i -> existing.add(i.song().id()));
                    int position = before.size();
                    for (Song song : songs) {
                        long id = new SongDAO().findOrCreate(c, song);
                        if (!existing.add(id)) continue;
                        if (position >= 100)
                            throw new IllegalArgumentException("방 재생목록은 최대 100곡입니다.");
                        try (var s =
                                c.prepareStatement(
                                        "INSERT INTO"
                                            + " room_playlist_items(room_id,song_id,position,added_by)"
                                            + " VALUES(?,?,?,?)")) {
                            s.setString(1, room);
                            s.setLong(2, id);
                            s.setInt(3, position++);
                            s.setObject(4, user);
                            s.executeUpdate();
                        }
                    }
                });
    }

    public List<PlaylistItem> remove(String room, long item) throws SQLException {
        return edit(
                room,
                (c, before) -> {
                    try (var s =
                            c.prepareStatement(
                                    "DELETE FROM room_playlist_items WHERE room_id=? AND id=?")) {
                        s.setString(1, room);
                        s.setLong(2, item);
                        s.executeUpdate();
                    }
                    order(c, before.stream().filter(i -> i.id() != item).toList());
                });
    }

    public List<PlaylistItem> move(String room, long item, long target) throws SQLException {
        return edit(
                room,
                (c, before) -> {
                    List<PlaylistItem> rows = new ArrayList<>(before);
                    int from = -1, to = target == 0 ? rows.size() - 1 : -1;
                    for (int i = 0; i < rows.size(); i++) {
                        if (rows.get(i).id() == item) from = i;
                        if (rows.get(i).id() == target) to = i;
                    }
                    if (from < 0 || to < 0)
                        throw new IllegalArgumentException("현재 방의 곡을 다시 선택하세요.");
                    rows.add(to, rows.remove(from));
                    order(c, rows);
                });
    }

    private void order(Connection c, List<PlaylistItem> rows) throws SQLException {
        try (var s = c.prepareStatement("UPDATE room_playlist_items SET position=? WHERE id=?")) {
            for (int i = 0; i < rows.size(); i++) {
                s.setInt(1, i);
                s.setLong(2, rows.get(i).id());
                s.addBatch();
            }
            s.executeBatch();
        }
    }
}
