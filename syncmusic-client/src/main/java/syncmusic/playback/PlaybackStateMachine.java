package syncmusic.playback;

import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * State objects own allowed transitions. Session IDs reject stale callbacks from disposed media.
 */
public final class PlaybackStateMachine {
    public enum Event {
        READY,
        PLAY,
        PAUSE,
        BUFFER,
        STOP,
        FAIL
    }

    private interface State {
        boolean accepts(Event event);
    }

    public enum Phase implements State {
        IDLE(Set.of()),
        LOADING(Set.of(Event.READY, Event.FAIL, Event.STOP)),
        READY(Set.of(Event.PLAY, Event.PAUSE, Event.STOP, Event.FAIL)),
        PLAYING(Set.of(Event.PAUSE, Event.BUFFER, Event.STOP, Event.FAIL)),
        PAUSED(Set.of(Event.PLAY, Event.STOP, Event.FAIL)),
        BUFFERING(Set.of(Event.PLAY, Event.PAUSE, Event.STOP, Event.FAIL)),
        STOPPED(Set.of(Event.PLAY, Event.FAIL)),
        ERROR(Set.of());
        private final Set<Event> events;

        Phase(Set<Event> events) {
            this.events = events;
        }

        public boolean accepts(Event event) {
            return events.contains(event);
        }
    }

    private String session;
    private Phase state = Phase.IDLE;
    private final List<Consumer<Phase>> observers = new CopyOnWriteArrayList<>();

    public void observe(Consumer<Phase> observer) {
        observers.add(observer);
    }

    private void set(Phase phase) {
        if (state != phase) {
            state = phase;
            observers.forEach(observer -> observer.accept(phase));
        }
    }

    public void load(String session) {
        this.session = Objects.requireNonNull(session);
        set(Phase.LOADING);
    }

    public boolean apply(String session, Event event) {
        if (!Objects.equals(this.session, session) || !state.accepts(event)) return false;
        set(
                switch (event) {
                    case READY -> Phase.READY;
                    case PLAY -> Phase.PLAYING;
                    case PAUSE -> Phase.PAUSED;
                    case BUFFER -> Phase.BUFFERING;
                    case STOP -> Phase.STOPPED;
                    case FAIL -> Phase.ERROR;
                });
        return true;
    }

    public void follow(String session, boolean preparing, boolean playing, boolean hasTrack) {
        if (!hasTrack) {
            clear();
            return;
        }
        if (!Objects.equals(this.session, session)) load(Objects.toString(session, "shared"));
        if (preparing) {
            set(Phase.LOADING);
            return;
        }
        if (state == Phase.LOADING) apply(this.session, Event.READY);
        apply(this.session, playing ? Event.PLAY : Event.PAUSE);
    }

    public Phase phase() {
        return state;
    }

    public void clear() {
        session = null;
        set(Phase.IDLE);
    }
}
