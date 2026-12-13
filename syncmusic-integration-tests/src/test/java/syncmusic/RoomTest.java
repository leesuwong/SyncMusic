package syncmusic;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import java.util.List;

class RoomTest {
    private final Room room = new Room();

    private Message state(long now) {
        return room.snapshot(now, List.of());
    }

    private void track() {
        room.apply(Message.track("a".repeat(64), "song.wav", 10_000), 1000);
    }

    @Test
    void playPauseResumeUsesElapsedTime() {
        track();
        room.apply(Message.command("PLAY"), 2000);
        assertEquals(3000, state(5000).position());
        room.apply(Message.command("PAUSE"), 5000);
        assertEquals(3000, state(9000).position());
        room.apply(Message.command("PLAY"), 9000);
        assertEquals(4000, state(10000).position());
    }

    @Test
    void seekClampsAndKeepsPlaybackMode() {
        track();
        room.apply(Message.command("SEEK", -1), 2000);
        assertEquals(0, state(2000).position());
        room.apply(Message.command("PLAY"), 2000);
        room.apply(Message.command("SEEK", 5000), 2500);
        assertEquals(5500, state(3000).position());
        assertTrue(state(3000).playing());
        room.apply(Message.command("SEEK", Long.MAX_VALUE), 3000);
        assertEquals(10000, state(3000).position());
        assertFalse(state(3000).playing());
    }

    @Test
    void endsAndPlayRestarts() {
        track();
        room.apply(Message.command("PLAY"), 1000);
        assertFalse(state(11000).playing());
        assertEquals(10000, state(12000).position());
        room.apply(Message.command("PLAY"), 13000);
        assertEquals(500, state(13500).position());
    }

    @Test
    void changeTrackResetsAndPauses() {
        track();
        room.apply(Message.command("PLAY"), 1000);
        room.apply(Message.track("b".repeat(64), "next", 20000), 5000);
        assertEquals("b".repeat(64), state(5000).track());
        assertEquals(0, state(5000).position());
        assertFalse(state(5000).playing());
    }

    @Test
    void invalidCommandsDoNotMutateState() {
        assertThrows(IllegalArgumentException.class, () -> room.apply(Message.command("PLAY"), 0));
        track();
        long rev = state(1000).revision();
        assertThrows(
                IllegalArgumentException.class,
                () -> room.apply(Message.track("bad", "bad", 10), 1000));
        assertThrows(
                IllegalArgumentException.class, () -> room.apply(Message.command("UNKNOWN"), 1000));
        assertEquals(rev, state(1000).revision());
    }
}
