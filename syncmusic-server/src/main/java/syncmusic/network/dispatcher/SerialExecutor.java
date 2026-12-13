package syncmusic.network.dispatcher;

import java.util.ArrayDeque;
import java.util.concurrent.*;

/** A bounded room mailbox over shared workers: a busy room consumes at most one worker. */
public final class SerialExecutor implements Executor {
    private final Executor workers;
    private final int capacity;
    private final ArrayDeque<Runnable> queue = new ArrayDeque<>();
    private boolean active;

    public SerialExecutor(Executor workers, int capacity) {
        this.workers = workers;
        this.capacity = capacity;
    }

    public synchronized void execute(Runnable command) {
        if (queue.size() >= capacity) throw new RejectedExecutionException("Room mailbox full");
        queue.add(command);
        if (!active) schedule();
    }

    private synchronized void schedule() {
        Runnable next = queue.poll();
        if (next == null) {
            active = false;
            return;
        }
        active = true;
        try {
            workers.execute(() -> {
                try {
                    next.run();
                } finally {
                    schedule();
                }
            });
        } catch (RejectedExecutionException e) {
            active = false;
            queue.clear();
            throw e;
        }
    }

    public synchronized int pending() {
        return queue.size();
    }
}
