package syncmusic;

import syncmusic.model.*;

import java.util.List;
import java.util.UUID;

/** Payload for version 6 envelopes; account, room, playback and search commands. */
public record Message(
        String type,
        String name,
        String track,
        String title,
        long duration,
        long position,
        boolean playing,
        long revision,
        long serverTime,
        long clientTime,
        String text,
        List<String> users,
        String roomId,
        String roomName,
        List<RoomInfo> rooms,
        List<PlaylistItem> playlist,
        List<RankingItem> rankings,
        String requestId,
        long itemId,
        Song song,
        int online,
        UserInfo user,
        List<UserPlaylist> collections,
        long playlistId,
        String password,
        String sessionToken,
        int filePort,
        String playbackSessionId,
        boolean preparing,
        long startAt,
        String messageId,
        ResumeSession resumeSession) {
    public Message(
            String type,
            String name,
            String track,
            String title,
            long duration,
            long position,
            boolean playing,
            long revision,
            long serverTime,
            long clientTime,
            String text,
            List<String> users,
            String roomId,
            String roomName,
            List<RoomInfo> rooms,
            List<PlaylistItem> playlist,
            List<RankingItem> rankings,
            String requestId,
            long itemId,
            Song song,
            int online,
            UserInfo user,
            List<UserPlaylist> collections,
            long playlistId,
            String password,
            String sessionToken,
            int filePort,
            String playbackSessionId,
            boolean preparing,
            long startAt,
            String messageId) {
        this(
                type,
                name,
                track,
                title,
                duration,
                position,
                playing,
                revision,
                serverTime,
                clientTime,
                text,
                users,
                roomId,
                roomName,
                rooms,
                playlist,
                rankings,
                requestId,
                itemId,
                song,
                online,
                user,
                collections,
                playlistId,
                password,
                sessionToken,
                filePort,
                playbackSessionId,
                preparing,
                startAt,
                messageId,
                null);
    }

    public Message(
            String type,
            String name,
            String track,
            String title,
            long duration,
            long position,
            boolean playing,
            long revision,
            long serverTime,
            long clientTime,
            String text,
            List<String> users,
            String roomId,
            String roomName,
            List<RoomInfo> rooms,
            List<PlaylistItem> playlist,
            List<RankingItem> rankings,
            String requestId,
            long itemId,
            Song song,
            int online,
            UserInfo user,
            List<UserPlaylist> collections,
            long playlistId,
            String password,
            String sessionToken,
            int filePort,
            String playbackSessionId,
            boolean preparing,
            long startAt) {
        this(
                type,
                name,
                track,
                title,
                duration,
                position,
                playing,
                revision,
                serverTime,
                clientTime,
                text,
                users,
                roomId,
                roomName,
                rooms,
                playlist,
                rankings,
                requestId,
                itemId,
                song,
                online,
                user,
                collections,
                playlistId,
                password,
                sessionToken,
                filePort,
                playbackSessionId,
                preparing,
                startAt,
                "CHAT".equals(type) && name != null && serverTime > 0
                        ? UUID.randomUUID().toString()
                        : null);
    }

    public Message(
            String type,
            String name,
            String track,
            String title,
            long duration,
            long position,
            boolean playing,
            long revision,
            long serverTime,
            long clientTime,
            String text,
            List<String> users,
            String roomId,
            String roomName,
            List<RoomInfo> rooms,
            List<PlaylistItem> playlist,
            List<RankingItem> rankings,
            String requestId,
            long itemId,
            Song song,
            int online) {
        this(
                type,
                name,
                track,
                title,
                duration,
                position,
                playing,
                revision,
                serverTime,
                clientTime,
                text,
                users,
                roomId,
                roomName,
                rooms,
                playlist,
                rankings,
                requestId,
                itemId,
                song,
                online,
                null,
                null,
                0,
                null,
                null,
                0,
                null,
                false,
                0);
    }

    public Message(
            String type,
            String name,
            String track,
            String title,
            long duration,
            long position,
            boolean playing,
            long revision,
            long serverTime,
            long clientTime,
            String text,
            List<String> users,
            String roomId,
            String roomName,
            List<RoomInfo> rooms) {
        this(
                type,
                name,
                track,
                title,
                duration,
                position,
                playing,
                revision,
                serverTime,
                clientTime,
                text,
                users,
                roomId,
                roomName,
                rooms,
                null,
                null,
                null,
                0,
                null,
                0);
    }

    public Message(
            String type,
            String name,
            String track,
            String title,
            long duration,
            long position,
            boolean playing,
            long revision,
            long serverTime,
            long clientTime,
            String text,
            List<String> users) {
        this(
                type,
                name,
                track,
                title,
                duration,
                position,
                playing,
                revision,
                serverTime,
                clientTime,
                text,
                users,
                null,
                null,
                null);
    }

    public Message inRoom(String id) {
        return withRoom(id, null);
    }

    public Message withRoom(String id, String label) {
        return new Message(
                type,
                name,
                track,
                title,
                duration,
                position,
                playing,
                revision,
                serverTime,
                clientTime,
                text,
                users,
                id,
                label,
                rooms,
                playlist,
                rankings,
                requestId,
                itemId,
                song,
                online,
                user,
                collections,
                playlistId,
                password,
                sessionToken,
                filePort,
                playbackSessionId,
                preparing,
                startAt,
                messageId,
                resumeSession);
    }

    public Message withResume(ResumeSession session) {
        return new Message(
                type,
                name,
                track,
                title,
                duration,
                position,
                playing,
                revision,
                serverTime,
                clientTime,
                text,
                users,
                roomId,
                roomName,
                rooms,
                playlist,
                rankings,
                requestId,
                itemId,
                song,
                online,
                user,
                collections,
                playlistId,
                password,
                sessionToken,
                filePort,
                playbackSessionId,
                preparing,
                startAt,
                messageId,
                session);
    }

    public Message correlated(String id) {
        return new Message(
                type,
                name,
                track,
                title,
                duration,
                position,
                playing,
                revision,
                serverTime,
                clientTime,
                text,
                users,
                roomId,
                roomName,
                rooms,
                playlist,
                rankings,
                id,
                itemId,
                song,
                online,
                user,
                collections,
                playlistId,
                password,
                sessionToken,
                filePort,
                playbackSessionId,
                preparing,
                startAt,
                messageId,
                resumeSession);
    }

    public Message identified() {
        if (requestId != null) return this;
        return new Message(
                type,
                name,
                track,
                title,
                duration,
                position,
                playing,
                revision,
                serverTime,
                clientTime,
                text,
                users,
                roomId,
                roomName,
                rooms,
                playlist,
                rankings,
                UUID.randomUUID().toString(),
                itemId,
                song,
                online,
                user,
                collections,
                playlistId,
                password,
                sessionToken,
                filePort,
                playbackSessionId,
                preparing,
                startAt,
                messageId,
                resumeSession);
    }

    public static Message playlist(List<PlaylistItem> items) {
        return playlist(items, List.of());
    }

    /** Optional contributor nicknames, aligned with playlist items, in the existing users field. */
    public static Message playlist(List<PlaylistItem> items, List<String> contributors) {
        return new Message(
                "PLAYLIST",
                null,
                null,
                null,
                0,
                0,
                false,
                0,
                0,
                0,
                null,
                List.copyOf(contributors),
                null,
                null,
                null,
                List.copyOf(items),
                null,
                null,
                0,
                null,
                0);
    }

    public static Message onlineResult(String requestId, String action, Song song) {
        return new Message(
                "ONLINE_IMPORTED",
                action,
                null,
                null,
                0,
                0,
                false,
                0,
                0,
                0,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                requestId,
                0,
                song,
                0);
    }

    public static Message rankings(List<RankingItem> rows) {
        return new Message(
                "RANKINGS",
                null,
                null,
                null,
                0,
                0,
                false,
                0,
                0,
                0,
                null,
                null,
                null,
                null,
                null,
                null,
                List.copyOf(rows),
                null,
                0,
                null,
                0);
    }

    public static Message add(Song song) {
        return new Message(
                        "ADD_SONG",
                        null,
                        null,
                        null,
                        0,
                        0,
                        false,
                        0,
                        0,
                        0,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        0,
                        song,
                        0)
                .identified();
    }

    public static Message chart(ChartPeriod period, List<RankingItem> rows) {
        return new Message(
                "RANKINGS",
                period.name(),
                null,
                null,
                0,
                0,
                false,
                0,
                System.currentTimeMillis(),
                0,
                null,
                null,
                null,
                null,
                null,
                null,
                List.copyOf(rows),
                null,
                0,
                null,
                0);
    }

    public static Message home(List<Song> recent, List<RankingItem> today) {
        var rows = new java.util.ArrayList<PlaylistItem>();
        for (Song song : recent) rows.add(new PlaylistItem(song.id(), song, rows.size()));
        return new Message(
                "HOME",
                null,
                null,
                null,
                0,
                0,
                false,
                0,
                System.currentTimeMillis(),
                0,
                null,
                null,
                null,
                null,
                null,
                List.copyOf(rows),
                List.copyOf(today),
                null,
                0,
                null,
                0);
    }

    public static Message item(String type, long id, int delta) {
        return new Message(
                        type, null, null, null, 0, delta, false, 0, 0, 0, null, null, null, null,
                        null, null, null, null, id, null, 0)
                .identified();
    }

    public static Message online(int count) {
        return new Message(
                "ONLINE", null, null, null, 0, 0, false, 0, 0, 0, null, null, null, null, null,
                null, null, null, 0, null, count);
    }

    public static Message reorder(long draggedId, long targetId) {
        return new Message(
                        "REORDER_ITEM",
                        null,
                        null,
                        null,
                        0,
                        targetId,
                        false,
                        0,
                        0,
                        0,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        draggedId,
                        null,
                        0)
                .identified();
    }

    public static Message createRoom(String name) {
        return command("CREATE_ROOM").withRoom(null, name);
    }

    public static Message joinRoom(String id) {
        return command("JOIN_ROOM").inRoom(id);
    }

    public static Message roomList(List<RoomInfo> rooms) {
        return new Message(
                "ROOM_LIST",
                null,
                null,
                null,
                0,
                0,
                false,
                0,
                0,
                0,
                null,
                null,
                null,
                null,
                List.copyOf(rooms));
    }

    public static Message command(String type) {
        return command(type, 0);
    }

    public static Message command(String type, long position) {
        return new Message(type, null, null, null, 0, position, false, 0, 0, 0, null, null)
                .identified();
    }

    public static Message hello(String name) {
        return new Message("HELLO", name, null, null, 0, 0, false, 0, 0, 0, null, null);
    }

    public static Message track(String hash, String title, long duration) {
        return new Message("TRACK", null, hash, title, duration, 0, false, 0, 0, 0, null, null)
                .identified();
    }

    public static Message chat(String text) {
        return notice("CHAT", null, text);
    }

    public static Message chatEvent(String sender, String text, UserInfo user, String requestId) {
        return new Message(
                        "CHAT",
                        sender,
                        null,
                        null,
                        0,
                        0,
                        false,
                        0,
                        System.currentTimeMillis(),
                        0,
                        text,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        requestId == null ? UUID.randomUUID().toString() : requestId,
                        0,
                        null,
                        0)
                .account(user, null, 0);
    }

    public static Message notice(String type, String name, String text) {
        return new Message(type, name, null, null, 0, 0, false, 0, 0, 0, text, null);
    }

    public static Message ping(long time) {
        return new Message("PING", null, null, null, 0, 0, false, 0, 0, time, null, null);
    }

    public static long now() {
        return System.nanoTime() / 1_000_000;
    }

    private Message data(
            UserInfo user,
            List<UserPlaylist> collections,
            long playlistId,
            String password,
            String token,
            int port,
            String session,
            boolean preparing,
            long startAt) {
        return new Message(
                type,
                name,
                track,
                title,
                duration,
                position,
                playing,
                revision,
                serverTime,
                clientTime,
                text,
                users,
                roomId,
                roomName,
                rooms,
                playlist,
                rankings,
                requestId,
                itemId,
                song,
                online,
                user,
                collections,
                playlistId,
                password,
                token,
                port,
                session,
                preparing,
                startAt,
                messageId,
                resumeSession);
    }

    public Message session(String session, boolean preparing, long startAt) {
        return data(
                user,
                collections,
                playlistId,
                password,
                sessionToken,
                filePort,
                session,
                preparing,
                startAt);
    }

    public Message collection(long id) {
        return data(
                user,
                collections,
                id,
                password,
                sessionToken,
                filePort,
                playbackSessionId,
                preparing,
                startAt);
    }

    public Message account(UserInfo user, String token, int port) {
        return data(
                user,
                collections,
                playlistId,
                null,
                token,
                port,
                playbackSessionId,
                preparing,
                startAt);
    }

    public static Message searchResults(String requestId, List<Song> songs) {
        var rows =
                java.util.stream.IntStream.range(0, songs.size())
                        .mapToObj(i -> new PlaylistItem(i + 1, songs.get(i), i))
                        .toList();
        return new Message(
                "SEARCH_RESULTS",
                null,
                null,
                null,
                0,
                0,
                false,
                0,
                0,
                0,
                null,
                null,
                null,
                null,
                null,
                rows,
                null,
                requestId,
                0,
                null,
                0);
    }

    public static Message auth(
            boolean register, String username, String password, String nickname) {
        return notice(register ? "REGISTER" : "LOGIN", username, nickname)
                .data(null, null, 0, password, null, 0, null, false, 0);
    }

    public static Message collections(List<UserPlaylist> lists) {
        return command("COLLECTIONS").data(null, lists, 0, null, null, 0, null, false, 0);
    }

    public static Message personalItems(long id, List<PlaylistItem> items) {
        return new Message(
                        "PERSONAL_ITEMS",
                        null,
                        null,
                        null,
                        0,
                        0,
                        false,
                        0,
                        0,
                        0,
                        null,
                        null,
                        null,
                        null,
                        null,
                        items,
                        null,
                        null,
                        0,
                        null,
                        0)
                .collection(id);
    }

    public static Message personalCommand(
            String type, long playlistId, long itemId, long target, String text) {
        return new Message(
                        type, null, null, null, 0, target, false, 0, 0, 0, text, null, null, null,
                        null, null, null, null, itemId, null, 0)
                .collection(playlistId)
                .identified();
    }

    public static Message personalSession(Song song, String session) {
        return new Message(
                        "PERSONAL_SESSION",
                        null,
                        null,
                        null,
                        0,
                        0,
                        false,
                        0,
                        0,
                        0,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        0,
                        song,
                        0)
                .session(session, false, 0);
    }
}
