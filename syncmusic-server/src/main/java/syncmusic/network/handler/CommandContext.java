package syncmusic.network.handler;

import syncmusic.*;
import syncmusic.model.*;

import java.sql.SQLException;

/** Handler-facing application port. It exposes neither sockets nor JDBC connections. */
public interface CommandContext {
    UserInfo user();

    String nickname();

    void requireRoom(Message message);

    void requireControl(Message message);

    void broadcast(Message message);

    void select(long item, String request) throws SQLException;

    void step(boolean forward, String request) throws SQLException;

    void play() throws SQLException;

    void pause();

    void seek(long position);

    void add(Song song) throws SQLException;

    void remove(long item) throws SQLException;

    void move(long item, long target) throws SQLException;

    void moveDelta(long item, int delta) throws SQLException;

    void ranking(ChartPeriod period) throws SQLException;

    void home(boolean subscribe) throws SQLException;
}
