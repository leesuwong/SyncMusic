package syncmusic;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import syncmusic.playback.PlaybackQueue;

import java.util.*;

class PlaybackQueueTest {
    @Test
    void shuffleCycleHistoryAndEdits() {
        var q = new PlaybackQueue(new Random(4));
        q.reconcile(List.of(1L, 2L, 3L, 4L));
        q.configure(true, PlaybackQueue.Repeat.OFF);
        Set<Long> played = new HashSet<>();
        List<Long> order = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            long n = q.next(true);
            assertTrue(played.add(n));
            order.add(n);
        }
        assertEquals(0, q.next(true));
        assertEquals(order.get(2).longValue(), q.previous());
        assertEquals(order.get(3).longValue(), q.next(false));
        q.reconcile(List.of(2L, 3L, 4L, 5L));
        assertEquals(5, q.next(true));
        assertEquals(0, q.next(true));
    }

    @Test
    void repeatsManualOverrideAndIndependentInstances() {
        var q = new PlaybackQueue();
        q.reconcile(List.of(1L, 2L));
        q.select(1);
        q.configure(false, PlaybackQueue.Repeat.ONE);
        assertEquals(1, q.next(true));
        assertEquals(2, q.next(false));
        assertEquals(2, q.next(true));
        assertEquals(1, q.previous());
        q.configure(false, PlaybackQueue.Repeat.ALL);
        assertEquals(2, q.next(false));
        assertEquals(1, q.next(true));
        var other = new PlaybackQueue();
        other.reconcile(List.of(9L));
        assertEquals(9, other.next(true));
        assertEquals(0, other.next(true));
    }
}
