package syncmusic.repository;

import syncmusic.model.*;

import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

public final class InMemoryRoomRepository implements RoomRepository {
    private final Map<String, RoomRecord> rooms = new LinkedHashMap<>();
    private final Map<String, List<PlaylistItem>> lists = new HashMap<>();
    private final AtomicLong ids = new AtomicLong();

    public synchronized List<RoomRecord> all() {
        return List.copyOf(rooms.values());
    }

    public synchronized RoomRecord create(String name, Long owner) {
        var r =
                new RoomRecord(
                        UUID.randomUUID().toString(), name, owner, null, false, false, "OFF", 0);
        rooms.put(r.id(), r);
        lists.put(r.id(), new ArrayList<>());
        return r;
    }

    public synchronized RoomRecord save(RoomRecord r) {
        if (!rooms.containsKey(r.id())) throw new IllegalArgumentException("삭제된 음악방입니다.");
        if (rooms.get(r.id()).revision() != r.revision())
            throw new IllegalArgumentException("방 설정이 변경되었습니다. 다시 시도하세요.");
        var saved =
                new RoomRecord(
                        r.id(),
                        r.name(),
                        r.ownerId(),
                        r.ownerName(),
                        r.everyoneControls(),
                        r.shuffle(),
                        r.repeatMode(),
                        r.revision() + 1);
        rooms.put(r.id(), saved);
        return saved;
    }

    public synchronized void delete(String room) {
        rooms.remove(room);
        lists.remove(room);
    }

    public synchronized List<PlaylistItem> playlist(String room) {
        return List.copyOf(lists.getOrDefault(room, List.of()));
    }

    public synchronized List<PlaylistItem> add(String room, List<Song> songs, Long user) {
        var existing = lists.get(room);
        if (existing == null) throw new IllegalArgumentException("삭제된 음악방입니다.");
        var rows = new ArrayList<>(existing);
        for (var song : songs)
            if (rows.stream().noneMatch(i -> i.song().fileHash().equals(song.fileHash()))) {
                if (rows.size() >= 100) throw new IllegalArgumentException("목록은 최대 100곡입니다.");
                rows.add(new PlaylistItem(ids.incrementAndGet(), song, rows.size()));
            }
        lists.put(room, rows);
        return playlist(room);
    }

    public synchronized List<PlaylistItem> remove(String room, long item) {
        lists.get(room).removeIf(i -> i.id() == item);
        return order(room);
    }

    public synchronized List<PlaylistItem> move(String room, long item, long target) {
        var rows = lists.get(room);
        int from = -1, to = target == 0 ? rows.size() - 1 : -1;
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).id() == item) from = i;
            if (rows.get(i).id() == target) to = i;
        }
        if (from < 0 || to < 0) throw new IllegalArgumentException("목록이 변경되었습니다.");
        rows.add(to, rows.remove(from));
        return order(room);
    }

    private List<PlaylistItem> order(String room) {
        var rows = lists.get(room);
        for (int i = 0; i < rows.size(); i++)
            rows.set(i, new PlaylistItem(rows.get(i).id(), rows.get(i).song(), i));
        return playlist(room);
    }
}
