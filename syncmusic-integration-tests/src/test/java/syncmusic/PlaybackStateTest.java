package syncmusic;

import static org.junit.jupiter.api.Assertions.*;

import static syncmusic.playback.PlaybackStateMachine.Event.*;
import static syncmusic.playback.PlaybackStateMachine.Phase.LOADING;
import static syncmusic.playback.PlaybackStateMachine.Phase.PLAYING;
import static syncmusic.playback.PlaybackStateMachine.Phase.STOPPED;

import org.junit.jupiter.api.Test;

import syncmusic.playback.PlaybackStateMachine;

class PlaybackStateTest {
    @Test
    void statesRejectDuplicateEndAndOldPlayerCallbacks() {
        var personal = new PlaybackStateMachine();
        var shared = new PlaybackStateMachine();
        var events = new java.util.ArrayList<PlaybackStateMachine.Phase>();
        personal.observe(events::add);
        assertFalse(personal.apply("old", PLAY));
        personal.load("old");
        assertTrue(personal.apply("old", READY));
        assertTrue(personal.apply("old", PLAY));
        shared.follow("room", false, true, true);
        personal.load("new");
        assertFalse(personal.apply("old", STOP));
        assertEquals(PLAYING, shared.phase());
        assertTrue(personal.apply("new", READY));
        assertTrue(personal.apply("new", PLAY));
        assertTrue(personal.apply("new", STOP));
        assertFalse(personal.apply("new", STOP));
        assertEquals(STOPPED, personal.phase());
        assertEquals(2, events.stream().filter(p -> p == LOADING).count());
    }

    @Test
    void observerRunsOnProvidedExecutorAndCanUnsubscribe() throws Exception {
        var tasks = new java.util.ArrayList<Runnable>();
        var received = new java.util.ArrayList<Message>();
        var bus = new syncmusic.network.ClientEvents(tasks::add);
        var subscription = bus.observe(event -> received.add(event.message()));
        bus.publish(2, Message.chat("test"));
        assertTrue(received.isEmpty());
        tasks.remove(0).run();
        assertEquals(1, received.size());
        subscription.close();
        bus.publish(3, Message.chat("ignored"));
        tasks.remove(0).run();
        assertEquals(1, received.size());
    }
}
