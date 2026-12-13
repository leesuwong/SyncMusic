package syncmusic;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class PlaybackClockTest {
    private Message state(boolean playing) {
        return new Message(
                "STATE", null, "a", "song", 10000, 2000, playing, 1, 5000, 0, null, null);
    }

    @Test
    void compensatesClockOffsetAndTransit() {
        PlaybackClock c = new PlaybackClock();
        c.observePong(1000, 1100, 5000);
        assertEquals(2150, c.target(state(true), 1200));
    }

    @Test
    void ignoresWorseRttAndDoesNotAdvancePausedTrack() {
        PlaybackClock c = new PlaybackClock();
        c.observePong(1000, 1100, 5000);
        c.observePong(2000, 3000, 90000);
        assertEquals(2150, c.target(state(true), 1200));
        assertEquals(2000, c.target(state(false), 99999));
        assertEquals(10000, c.target(state(true), 99999));
    }

    @Test
    void initialStateWorksBeforePing() {
        PlaybackClock c = new PlaybackClock();
        c.observeState(5000, 1000);
        assertEquals(2100, c.target(state(true), 1100));
    }
}
