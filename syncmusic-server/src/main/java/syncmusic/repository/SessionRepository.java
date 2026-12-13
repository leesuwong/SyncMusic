package syncmusic.repository;

import syncmusic.model.*;

import java.sql.SQLException;

public interface SessionRepository {
    record Restored(UserInfo user, ResumeSession session) {}

    ResumeSession issue(long user) throws SQLException;

    Restored rotate(String token) throws SQLException;

    void room(long user, String room) throws SQLException;

    void revoke(long user) throws SQLException;
}
