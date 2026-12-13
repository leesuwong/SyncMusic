package syncmusic.reconnect;

import java.util.function.DoubleSupplier;

public final class ReconnectPolicy {
    private final DoubleSupplier random;

    public ReconnectPolicy() {
        this(Math::random);
    }

    public ReconnectPolicy(DoubleSupplier random) {
        this.random = random;
    }

    public long delay(int attempt) {
        if (attempt < 1 || attempt > 10)
            throw new IllegalArgumentException("Reconnect attempts are 1..10");
        long seconds = Math.min(30, 1L << Math.min(attempt - 1, 5));
        return (long) (seconds * 1000 * (0.8 + random.getAsDouble() * 0.4));
    }
}
