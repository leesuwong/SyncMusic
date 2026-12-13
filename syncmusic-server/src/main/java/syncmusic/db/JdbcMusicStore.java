package syncmusic.db;

import syncmusic.model.*;

import java.sql.SQLException;
import java.util.List;

public final class JdbcMusicStore implements MusicStore {
    public UserDAO userAccounts() {
        return new UserDAO(db);
    }

    public UserInfo updateNickname(long user, String nickname) throws SQLException {
        return new UserDAO(db).nickname(user, nickname);
    }

    public UserInfo updatePassword(long user, String current, String next) throws SQLException {
        return new UserDAO(db).password(user, current, next);
    }

    public List<FavoriteEntry> favorites(long user) throws SQLException {
        return new FavoriteDAO(db).list(user);
    }

    public List<FavoriteEntry> setFavorite(long user, long song, boolean selected)
            throws SQLException {
        return new FavoriteDAO(db).set(user, song, selected);
    }

    public void bindMetrics(io.micrometer.core.instrument.MeterRegistry registry)
            throws SQLException {
        db.dataSource()
                .setMetricsTrackerFactory(
                        new com.zaxxer.hikari.metrics.micrometer.MicrometerMetricsTrackerFactory(
                                registry));
        charts.bindMetrics(registry);
        io.micrometer.core.instrument.binder.cache.CaffeineCacheMetrics.monitor(
                registry, metadata, "song_metadata");
    }

    private final DBConnection db;

    public syncmusic.repository.RoomRepository rooms() {
        return new syncmusic.infrastructure.database.JdbcRoomRepository(db);
    }

    public syncmusic.repository.SessionRepository sessions() {
        return new syncmusic.infrastructure.database.JdbcSessionRepository(db);
    }

    @Override
    public void close() {
        db.close();
    }

    public Song importOnline(Song song) throws SQLException {
        if (!song.online()) throw new IllegalArgumentException("인터넷 음악이 아닙니다.");
        try (var c = db.open()) {
            SongDAO dao = new SongDAO();
            long id = dao.findOrCreate(c, song);
            metadata.invalidate(id);
            charts.invalidate();
            return dao.find(c, id);
        }
    }

    private final PlaylistDAO playlist;
    private final PlayHistoryDAO history;
    private final syncmusic.application.service.ChartService charts;
    private final com.github.benmanes.caffeine.cache.Cache<Long, Song> metadata =
            com.github.benmanes.caffeine.cache.Caffeine.newBuilder()
                    .maximumSize(2048)
                    .expireAfterWrite(java.time.Duration.ofMinutes(2))
                    .recordStats()
                    .build();
    private final UserDAO users;
    private final PersonalPlaylistDAO personal;
    private final SongFileDAO files;

    public JdbcMusicStore(DBConnection db) {
        this.db = db;
        playlist = new PlaylistDAO(db);
        history = new PlayHistoryDAO(db);
        charts = new syncmusic.application.service.ChartService(history);
        users = new UserDAO(db);
        personal = new PersonalPlaylistDAO(db);
        files = new SongFileDAO(db);
    }

    public List<PlaylistItem> playlist() throws SQLException {
        return playlist.list();
    }

    public List<PlaylistItem> add(Song song) throws SQLException {
        return playlist.add(song);
    }

    public List<PlaylistItem> remove(long id) throws SQLException {
        return playlist.remove(id);
    }

    public List<PlaylistItem> move(long id, int delta) throws SQLException {
        return playlist.move(id, delta);
    }

    public List<PlaylistItem> moveTo(long id, long targetId) throws SQLException {
        return playlist.moveTo(id, targetId);
    }

    public void record(long id, String token) throws SQLException {
        history.record(id, token);
        charts.invalidate();
    }

    public void recordShared(long id, String token, String room) throws SQLException {
        history.record(id, token, null, "SHARED", room);
        charts.invalidate();
    }

    public List<RankingItem> rankings() throws SQLException {
        return charts.top10(ChartPeriod.ALL);
    }

    public List<RankingItem> rankings(ChartPeriod period) throws SQLException {
        return charts.top10(period);
    }

    public List<Song> recent(long user) throws SQLException {
        return history.recent(user);
    }

    public void invalidateCharts() {
        charts.invalidate();
    }

    public boolean accountsEnabled() {
        return true;
    }

    public UserInfo register(String username, String password, String nickname)
            throws SQLException {
        return users.register(username, password, nickname);
    }

    public UserInfo login(String username, String password) throws SQLException {
        return users.login(username, password);
    }

    public List<UserPlaylist> collections(long user) throws SQLException {
        return personal.list(user);
    }

    public long createCollection(long user, String name) throws SQLException {
        return personal.create(user, name);
    }

    public void renameCollection(long user, long id, String name) throws SQLException {
        personal.rename(user, id, name);
    }

    public void deleteCollection(long user, long id) throws SQLException {
        personal.delete(user, id);
    }

    public List<PlaylistItem> personal(long user, long id) throws SQLException {
        return personal.items(user, id);
    }

    public List<PlaylistItem> addPersonal(long user, long id, List<Long> songs)
            throws SQLException {
        return personal.add(user, id, songs);
    }

    public List<PlaylistItem> removePersonal(long user, long id, long item) throws SQLException {
        return personal.remove(user, id, item);
    }

    public List<PlaylistItem> reorderPersonal(long user, long id, long item, long target)
            throws SQLException {
        return personal.moveTo(user, id, item, target);
    }

    public Song song(long id) throws SQLException {
        Song cached = metadata.getIfPresent(id);
        if (cached != null) return cached;
        Song loaded = files.song(id);
        metadata.put(id, loaded);
        return loaded;
    }

    public List<PlaylistItem> addAll(List<Song> songs) throws SQLException {
        return playlist.addAll(songs);
    }

    public void recordPersonal(long user, long song, String token) throws SQLException {
        history.record(song, token, user, "PERSONAL");
        charts.invalidate();
    }

    public Song uploadForUser(long user, Song song, java.nio.file.Path path, long size, String mime)
            throws SQLException, java.io.IOException {
        Song saved = files.upload(song, path, size, mime, user);
        metadata.invalidate(saved.id());
        charts.invalidate();
        return saved;
    }

    public Song upload(Song song, java.nio.file.Path path, long size, String mime)
            throws SQLException, java.io.IOException {
        Song saved = files.upload(song, path, size, mime);
        metadata.invalidate(saved.id());
        charts.invalidate();
        return saved;
    }

    public void download(long song, java.io.OutputStream out)
            throws SQLException, java.io.IOException {
        files.download(song, out);
    }
}
