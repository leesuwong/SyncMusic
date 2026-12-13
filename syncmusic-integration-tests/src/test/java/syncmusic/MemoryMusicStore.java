package syncmusic;

import syncmusic.db.MusicStore;
import syncmusic.model.*;

import java.util.*;

/** 단위 테스트 전용. 운영 서버에서는 사용하지 않습니다. */
class MemoryMusicStore implements MusicStore {
    private final syncmusic.repository.RoomRepository roomRepository =
            new syncmusic.repository.InMemoryRoomRepository();

    public syncmusic.repository.RoomRepository rooms() {
        return roomRepository;
    }

    final List<PlaylistItem> items = new ArrayList<>();
    final Map<Long, Song> songs = new LinkedHashMap<>();
    final Map<String, Long> events = new LinkedHashMap<>();
    long sequence;

    public synchronized List<PlaylistItem> playlist() {
        return List.copyOf(items);
    }

    public synchronized List<PlaylistItem> add(Song s) {
        s.validate();
        if (items.stream().anyMatch(i -> i.song().fileHash().equals(s.fileHash())))
            return playlist();
        long id = ++sequence;
        Song song = new Song(id, s.title(), s.artist(), s.fileName(), s.fileHash(), s.durationMs());
        songs.put(id, song);
        items.add(new PlaylistItem(id, song, items.size()));
        return playlist();
    }

    public synchronized List<PlaylistItem> remove(long id) {
        items.removeIf(i -> i.id() == id);
        order();
        return playlist();
    }

    public synchronized List<PlaylistItem> move(long id, int delta) {
        for (int i = 0; i < items.size(); i++)
            if (items.get(i).id() == id) {
                if (i + delta >= 0 && i + delta < items.size())
                    Collections.swap(items, i, i + delta);
                break;
            }
        order();
        return playlist();
    }

    private void order() {
        for (int i = 0; i < items.size(); i++)
            items.set(i, new PlaylistItem(items.get(i).id(), items.get(i).song(), i));
    }

    public synchronized List<PlaylistItem> moveTo(long id, long targetId) {
        int source = -1, target = targetId == 0 ? items.size() - 1 : -1;
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).id() == id) source = i;
            if (items.get(i).id() == targetId) target = i;
        }
        if (source < 0 || target < 0) throw new IllegalArgumentException("곡 목록이 변경됐어요.");
        items.add(target, items.remove(source));
        order();
        return playlist();
    }

    public synchronized void record(long id, String token) {
        events.putIfAbsent(token, id);
    }

    public synchronized List<RankingItem> rankings() {
        Map<Long, Long> counts = new HashMap<>();
        events.values().forEach(id -> counts.merge(id, 1L, Long::sum));
        List<Long> ids = new ArrayList<>(counts.keySet());
        ids.sort(
                Comparator.<Long>comparingLong(counts::get)
                        .reversed()
                        .thenComparingLong(Long::longValue));
        List<RankingItem> result = new ArrayList<>();
        for (long id : ids) {
            if (result.size() == 10) break;
            result.add(
                    new RankingItem(result.size() + 1, id, songs.get(id).title(), counts.get(id)));
        }
        return result;
    }
}
