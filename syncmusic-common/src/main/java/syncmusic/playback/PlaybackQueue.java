package syncmusic.playback;

import java.util.*;

/** Queue policy shared by independent personal and room playback instances. IDs are queue IDs. */
public final class PlaybackQueue {
    public enum Repeat {
        OFF,
        ALL,
        ONE
    }

    private interface Order {
        List<Long> arrange(List<Long> ids, Random random);
    }

    private static final Order SEQUENTIAL = (ids, random) -> new ArrayList<>(ids);
    private static final Order RANDOM =
            (ids, random) -> {
                var result = new ArrayList<>(ids);
                Collections.shuffle(result, random);
                return result;
            };
    private final Random random;
    private List<Long> items = List.of();
    private final List<Long> remaining = new ArrayList<>(), history = new ArrayList<>();
    private int cursor = -1;
    private boolean shuffle;
    private Repeat repeat = Repeat.OFF;

    public PlaybackQueue() {
        this(new Random());
    }

    public PlaybackQueue(Random random) {
        this.random = random;
    }

    public void clear() {
        items = List.of();
        remaining.clear();
        history.clear();
        cursor = -1;
    }

    public void configure(boolean shuffle, Repeat repeat) {
        if (this.shuffle != shuffle) {
            this.shuffle = shuffle;
            remaining.clear();
            remaining.addAll(
                    order().arrange(items.stream().filter(id -> id != current()).toList(), random));
        }
        this.repeat = Objects.requireNonNull(repeat);
    }

    private Order order() {
        return shuffle ? RANDOM : SEQUENTIAL;
    }

    public void reconcile(List<Long> ids) {
        List<Long> unique = ids.stream().distinct().toList();
        remaining.removeIf(id -> !unique.contains(id));
        var added = unique.stream().filter(id -> !items.contains(id)).toList();
        remaining.addAll(order().arrange(added, random));
        items = unique;
        // Keep history slots, including removed songs; previous/next skip missing IDs.
    }

    public long current() {
        return cursor < 0 ? 0 : history.get(cursor);
    }

    public void select(long id) {
        if (!items.contains(id)) throw new IllegalArgumentException("현재 목록에 없는 음악입니다.");
        if (current() == id) {
            remaining.remove(id);
            return;
        }
        while (history.size() > cursor + 1) history.remove(history.size() - 1);
        history.add(id);
        cursor = history.size() - 1;
        remaining.remove(id);
        if (history.size() > 1000) {
            history.remove(0);
            cursor--;
        }
    }

    public long previous() {
        for (int i = cursor - 1; i >= 0; i--)
            if (items.contains(history.get(i))) {
                cursor = i;
                return current();
            }
        return 0;
    }

    public long next(boolean automatic) {
        if (items.isEmpty()) return 0;
        if (automatic && repeat == Repeat.ONE && items.contains(current())) return current();
        for (int i = cursor + 1; i < history.size(); i++)
            if (items.contains(history.get(i))) {
                cursor = i;
                return current();
            }
        long id;
        if (shuffle) {
            if (remaining.isEmpty()) {
                if (repeat != Repeat.ALL) return 0;
                remaining.addAll(RANDOM.arrange(items, random));
                if (remaining.size() > 1 && remaining.get(0) == current())
                    Collections.swap(remaining, 0, 1);
            }
            id = remaining.get(0);
        } else {
            int next = items.indexOf(current()) + 1;
            if (next >= items.size()) {
                if (repeat != Repeat.ALL) return 0;
                next = 0;
            }
            id = items.get(next);
        }
        select(id);
        return id;
    }

    public boolean shuffle() {
        return shuffle;
    }

    public Repeat repeat() {
        return repeat;
    }
}
