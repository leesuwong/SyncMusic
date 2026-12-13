package syncmusic.network;

import syncmusic.Message;

import java.util.concurrent.*;
import java.util.function.Consumer;

/** Subscribers choose the UI executor; socket code has no dependency on JavaFX. */
public final class ClientEvents {
    public record Event(long generation, Message message) {}

    private final Executor executor;
    private final CopyOnWriteArrayList<Consumer<Event>> observers = new CopyOnWriteArrayList<>();

    public ClientEvents(Executor executor) {
        this.executor = executor;
    }

    public AutoCloseable observe(Consumer<Event> observer) {
        observers.add(observer);
        return () -> observers.remove(observer);
    }

    public void publish(long generation, Message message) {
        var event = new Event(generation, message);
        executor.execute(() -> observers.forEach(observer -> observer.accept(event)));
    }

    public void clear() {
        observers.clear();
    }
}
