package syncmusic.db;

import syncmusic.model.*;

import java.sql.SQLException;
import java.util.List;

/** 실제 서버는 JdbcMusicStore, 단위 테스트는 테스트 전용 구현을 사용합니다. */
public interface MusicStore extends AutoCloseable {
    default List<FavoriteEntry> favorites(long user) throws SQLException {
        return List.of();
    }

    default List<FavoriteEntry> setFavorite(long user, long song, boolean selected)
            throws SQLException {
        throw new UnsupportedOperationException();
    }

    default UserInfo updateNickname(long user, String nickname) throws SQLException {
        throw new UnsupportedOperationException();
    }

    default UserInfo updatePassword(long user, String current, String next) throws SQLException {
        throw new UnsupportedOperationException();
    }

    @Override
    default void close() {}

    syncmusic.repository.RoomRepository rooms();

    default syncmusic.repository.SessionRepository sessions() {
        throw new UnsupportedOperationException("Accounts not supported");
    }

    default Song importOnline(Song song) throws SQLException {
        throw new UnsupportedOperationException();
    }

    List<PlaylistItem> playlist() throws SQLException;

    List<PlaylistItem> add(Song song) throws SQLException;

    List<PlaylistItem> remove(long itemId) throws SQLException;

    List<PlaylistItem> move(long itemId, int delta) throws SQLException;

    List<PlaylistItem> moveTo(long itemId, long targetId) throws SQLException;

    void record(long songId, String playbackToken) throws SQLException;

    default void recordShared(long songId, String playbackToken, String roomId)
            throws SQLException {
        record(songId, playbackToken);
    }

    List<RankingItem> rankings() throws SQLException;

    default List<RankingItem> rankings(ChartPeriod period) throws SQLException {
        return rankings();
    }

    default List<Song> recent(long user) throws SQLException {
        return List.of();
    }

    default void invalidateCharts() {}

    default boolean accountsEnabled() {
        return false;
    }

    default UserInfo register(String username, String password, String nickname)
            throws SQLException {
        throw new UnsupportedOperationException();
    }

    default UserInfo login(String username, String password) throws SQLException {
        throw new UnsupportedOperationException();
    }

    default List<UserPlaylist> collections(long user) throws SQLException {
        return List.of();
    }

    default long createCollection(long user, String name) throws SQLException {
        throw new UnsupportedOperationException();
    }

    default void renameCollection(long user, long id, String name) throws SQLException {
        throw new UnsupportedOperationException();
    }

    default void deleteCollection(long user, long id) throws SQLException {
        throw new UnsupportedOperationException();
    }

    default List<PlaylistItem> personal(long user, long id) throws SQLException {
        throw new UnsupportedOperationException();
    }

    default List<PlaylistItem> addPersonal(long user, long id, List<Long> songs)
            throws SQLException {
        throw new UnsupportedOperationException();
    }

    default List<PlaylistItem> removePersonal(long user, long id, long item) throws SQLException {
        throw new UnsupportedOperationException();
    }

    default List<PlaylistItem> reorderPersonal(long user, long id, long item, long target)
            throws SQLException {
        throw new UnsupportedOperationException();
    }

    default Song song(long id) throws SQLException {
        return playlist().stream()
                .map(PlaylistItem::song)
                .filter(s -> s.id() == id)
                .findFirst()
                .orElseThrow();
    }

    default List<PlaylistItem> addAll(List<Song> songs) throws SQLException {
        for (Song song : songs) add(song);
        return playlist();
    }

    default void recordPersonal(long user, long song, String token) throws SQLException {
        record(song, token);
    }

    default Song uploadForUser(
            long user, Song song, java.nio.file.Path temporary, long size, String mime)
            throws SQLException, java.io.IOException {
        return upload(song, temporary, size, mime);
    }

    default Song upload(Song song, java.nio.file.Path temporary, long size, String mime)
            throws SQLException, java.io.IOException {
        throw new UnsupportedOperationException();
    }

    default void download(long song, java.io.OutputStream out)
            throws SQLException, java.io.IOException {
        throw new UnsupportedOperationException();
    }
}
