package syncmusic.network.handler;

import syncmusic.*;
import syncmusic.network.dispatcher.CommandDispatcher;

import java.sql.SQLException;

public final class PlaybackHandler implements CommandDispatcher.Handler<CommandContext> {
    public void handle(CommandContext context, Message message) throws SQLException {
        context.requireControl(message);
        switch (message.type()) {
            case "PLAY_ITEM" -> context.select(message.itemId(), message.requestId());
            case "NEXT", "PREVIOUS" ->
                    context.step(message.type().equals("NEXT"), message.requestId());
            case "PLAY" -> context.play();
            case "PAUSE" -> context.pause();
            case "SEEK" -> context.seek(message.position());
            default -> throw new IllegalArgumentException("지원하지 않는 재생 명령입니다.");
        }
    }
}
