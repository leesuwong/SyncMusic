package syncmusic.network.dispatcher;

import syncmusic.Message;

import java.sql.SQLException;
import java.util.*;

public final class CommandDispatcher<C> {
    @FunctionalInterface
    public interface Handler<C> {
        void handle(C context, Message message) throws SQLException;
    }

    private final Map<String, Handler<C>> handlers = new HashMap<>();

    public CommandDispatcher<C> register(Handler<C> handler, String... types) {
        for (String type : types)
            if (handlers.putIfAbsent(type, handler) != null)
                throw new IllegalStateException("Duplicate handler: " + type);
        return this;
    }

    public boolean dispatch(C context, Message message) throws SQLException {
        var handler = handlers.get(message.type());
        if (handler == null) return false;
        handler.handle(context, message);
        return true;
    }
}
