package syncmusic.repository;

import syncmusic.model.*;

import java.sql.SQLException;
import java.util.List;

public interface RoomRepository {
    List<RoomRecord> all() throws SQLException;

    RoomRecord create(String name, Long owner) throws SQLException;

    RoomRecord save(RoomRecord room) throws SQLException;

    void delete(String room) throws SQLException;

    List<PlaylistItem> playlist(String room) throws SQLException;

    default java.util.Map<Long, String> contributors(String room) throws SQLException {
        return java.util.Map.of();
    }

    List<PlaylistItem> add(String room, List<Song> songs, Long user) throws SQLException;

    List<PlaylistItem> remove(String room, long item) throws SQLException;

    List<PlaylistItem> move(String room, long item, long target) throws SQLException;
}
