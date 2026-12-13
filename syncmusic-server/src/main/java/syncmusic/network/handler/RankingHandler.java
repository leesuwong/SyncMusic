package syncmusic.network.handler;

import syncmusic.*;
import syncmusic.model.ChartPeriod;
import syncmusic.network.dispatcher.CommandDispatcher;

import java.sql.SQLException;

public final class RankingHandler implements CommandDispatcher.Handler<CommandContext> {
    public void handle(CommandContext context, Message message) throws SQLException {
        if (message.type().equals("RANKINGS"))
            context.ranking(
                    message.text() == null ? ChartPeriod.ALL : ChartPeriod.valueOf(message.text()));
        else {
            if (context.user() == null) throw new IllegalArgumentException("로그인 후 이용하세요.");
            context.home(message.type().equals("HOME"));
        }
    }
}
