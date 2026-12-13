package syncmusic.db;

import syncmusic.model.*;

import java.sql.*;
import java.util.*;

public final class PlaylistDAO {
    public static final int MAX_ITEMS = 100;
    private final DBConnection db;

    public PlaylistDAO(DBConnection db) {
        this.db = db;
    }

    public List<PlaylistItem> list() throws SQLException {
        try (Connection c = db.open()) {
            return list(c);
        }
    }

    private List<PlaylistItem> list(Connection c) throws SQLException {
        String sql =
                "SELECT p.id,p.position,"
                        + SongDAO.COLUMNS
                        + " FROM server_playlist p JOIN songs s ON s.id=p.song_id ORDER BY"
                        + " p.position,p.id";
        List<PlaylistItem> result = new ArrayList<>();
        try (PreparedStatement s = c.prepareStatement(sql);
                ResultSet r = s.executeQuery()) {
            while (r.next())
                result.add(
                        new PlaylistItem(r.getLong("id"), SongDAO.read(r), r.getInt("position")));
        }
        return List.copyOf(result);
    }

    @FunctionalInterface
    private interface Edit {
        void run(Connection c, List<PlaylistItem> before) throws SQLException;
    }

    private List<PlaylistItem> transaction(Edit edit) throws SQLException {
        try (Connection c = db.open()) {
            c.setAutoCommit(false);
            try {
                // 빈 재생목록에서도 하나의 행을 잠가 동시 추가/정렬을 직렬화합니다.
                try (PreparedStatement lock =
                                c.prepareStatement(
                                        "SELECT id FROM playlist_lock WHERE id=1 FOR UPDATE");
                        ResultSet r = lock.executeQuery()) {
                    if (!r.next()) throw new SQLException("schema.sql 초기화가 필요합니다.");
                }
                List<PlaylistItem> before = list(c);
                edit.run(c, before);
                List<PlaylistItem> after = list(c);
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

    public List<PlaylistItem> add(Song song) throws SQLException {
        return addAll(List.of(song));
    }

    public List<PlaylistItem> addAll(List<Song> songs) throws SQLException {
        songs.forEach(Song::validate);
        return transaction((c, before) -> {
            Set<String> included = new HashSet<>();
            before.forEach(i -> included.add(i.song().fileHash()));
            int position = before.size();
            for (Song song : songs) {
                if (!included.add(song.fileHash())) continue;
                if (position >= MAX_ITEMS)
                    throw new IllegalArgumentException("공유 재생목록에는 최대 100곡을 담을 수 있습니다.");
                long songId = new SongDAO().findOrCreate(c, song);
                try (PreparedStatement s =
                        c.prepareStatement(
                                "INSERT INTO server_playlist(song_id,position) VALUES(?,?)")) {
                    s.setLong(1, songId);
                    s.setInt(2, position++);
                    s.executeUpdate();
                }
            }
        });
    }

    public List<PlaylistItem> remove(long id) throws SQLException {
        return transaction((c, before) -> {
            if (before.stream().noneMatch(item -> item.id() == id)) return;
            try (PreparedStatement s =
                    c.prepareStatement("DELETE FROM server_playlist WHERE id=?")) {
                s.setLong(1, id);
                s.executeUpdate();
            }
            reorder(c, before.stream().filter(item -> item.id() != id).toList());
        });
    }

    public List<PlaylistItem> move(long id, int delta) throws SQLException {
        if (delta != -1 && delta != 1) throw new IllegalArgumentException("이동 방향이 올바르지 않습니다.");
        return transaction((c, before) -> {
            List<PlaylistItem> order = new ArrayList<>(before);
            int index = -1;
            for (int i = 0; i < order.size(); i++) if (order.get(i).id() == id) index = i;
            if (index < 0) throw new IllegalArgumentException("이미 삭제된 곡입니다.");
            if (index + delta < 0 || index + delta >= order.size()) return;
            Collections.swap(order, index, index + delta);
            reorder(c, order);
        });
    }

    /** 드래그한 곡을 대상 곡의 현재 순번으로 이동합니다. targetId=0이면 맨 뒤입니다. */
    public List<PlaylistItem> moveTo(long id, long targetId) throws SQLException {
        return transaction((c, before) -> {
            List<PlaylistItem> order = new ArrayList<>(before);
            int source = -1, target = targetId == 0 ? order.size() - 1 : -1;
            for (int i = 0; i < order.size(); i++) {
                if (order.get(i).id() == id) source = i;
                if (order.get(i).id() == targetId) target = i;
            }
            if (source < 0 || target < 0)
                throw new IllegalArgumentException("곡 목록이 변경됐어요. 다시 끌어서 이동하세요.");
            if (source == target) return;
            PlaylistItem moved = order.remove(source);
            order.add(target, moved);
            reorder(c, order);
        });
    }

    private void reorder(Connection c, List<PlaylistItem> order) throws SQLException {
        try (PreparedStatement s =
                c.prepareStatement("UPDATE server_playlist SET position=? WHERE id=?")) {
            for (int i = 0; i < order.size(); i++) {
                s.setInt(1, i);
                s.setLong(2, order.get(i).id());
                s.addBatch();
            }
            s.executeBatch();
        }
    }
}
