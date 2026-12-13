package syncmusic.network.handler;

import syncmusic.*;
import syncmusic.network.dispatcher.CommandDispatcher;

import java.sql.SQLException;

public final class PlaylistHandler implements CommandDispatcher.Handler<CommandContext> {
    public void handle(CommandContext context, Message message) throws SQLException {
        if (message.type().equals("ADD_SONG")) {
            context.requireRoom(message);
            if (message.song() == null) throw new IllegalArgumentException("곡 정보가 없습니다.");
            context.add(message.song());
            return;
        }
        context.requireControl(message);
        switch (message.type()) {
            case "REMOVE_ITEM" -> context.remove(message.itemId());
            case "REORDER_ITEM" -> context.move(message.itemId(), message.position());
            case "MOVE_ITEM" -> {
                if (message.position() != -1 && message.position() != 1)
                    throw new IllegalArgumentException("이동 방향이 올바르지 않습니다.");
                context.moveDelta(message.itemId(), (int) message.position());
            }
            default -> throw new IllegalArgumentException("지원하지 않는 목록 명령입니다.");
        }
    }
}
