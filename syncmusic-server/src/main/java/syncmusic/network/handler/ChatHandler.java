package syncmusic.network.handler;

import syncmusic.*;
import syncmusic.network.dispatcher.CommandDispatcher;

public final class ChatHandler implements CommandDispatcher.Handler<CommandContext> {
    public void handle(CommandContext context, Message message) {
        context.requireRoom(message);
        ChatPolicy.validate(message.text());
        context.broadcast(
                Message.chatEvent(
                        context.nickname(), message.text(), context.user(), message.requestId()));
    }
}
