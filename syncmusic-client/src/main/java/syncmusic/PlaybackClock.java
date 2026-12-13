package syncmusic;

/** NTP-style midpoint estimate, retaining the lowest RTT sample per connection. */
public final class PlaybackClock {
    private double offset;
    private long bestRtt = Long.MAX_VALUE;
    private boolean initialized;

    public synchronized void observeState(long serverTime, long receivedAt) {
        if (!initialized) {
            offset = serverTime - receivedAt;
            initialized = true;
        }
    }

    public synchronized void observePong(long sentAt, long receivedAt, long serverTime) {
        long rtt = receivedAt - sentAt;
        if (rtt >= 0 && rtt <= bestRtt) {
            bestRtt = rtt;
            offset = serverTime - (sentAt + rtt / 2.0);
            initialized = true;
        }
    }

    public synchronized long target(Message state, long now) {
        double elapsed =
                state.playing()
                        ? Math.max(0, now + offset - Math.max(state.serverTime(), state.startAt()))
                        : 0;
        return (long) Math.max(0, Math.min(state.duration(), state.position() + elapsed));
    }

    public synchronized boolean started(Message state, long now) {
        return state.startAt() == 0 || now + offset >= state.startAt();
    }
}
