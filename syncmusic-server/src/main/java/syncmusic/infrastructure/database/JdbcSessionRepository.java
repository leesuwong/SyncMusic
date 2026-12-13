package syncmusic.infrastructure.database;

import syncmusic.db.DBConnection;
import syncmusic.model.*;
import syncmusic.repository.SessionRepository;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.sql.*;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;

public final class JdbcSessionRepository implements SessionRepository {
    private final DBConnection db;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public JdbcSessionRepository(DBConnection db) {
        this(db, Clock.systemUTC());
    }

    public JdbcSessionRepository(DBConnection db, Clock clock) {
        this.db = db;
        this.clock = clock;
    }

    private static String hash(String token) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }

    private ResumeSession insert(Connection c, long user, String room) throws SQLException {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        long expiry = clock.millis() + Duration.ofHours(12).toMillis();
        try (var s =
                c.prepareStatement(
                        "INSERT INTO auth_sessions(token_hash,user_id,room_id,expires_at)"
                                + " VALUES(?,?,?,?)")) {
            s.setString(1, hash(token));
            s.setLong(2, user);
            s.setString(3, room);
            s.setTimestamp(
                    4, new Timestamp(expiry), Calendar.getInstance(TimeZone.getTimeZone("UTC")));
            s.executeUpdate();
        }
        return new ResumeSession(token, expiry, room);
    }

    public ResumeSession issue(long user) throws SQLException {
        try (var c = db.open()) {
            c.setAutoCommit(false);
            try {
                try (var s =
                        c.prepareStatement(
                                "DELETE FROM auth_sessions WHERE user_id=? OR expires_at<=?")) {
                    s.setLong(1, user);
                    s.setTimestamp(2, new Timestamp(clock.millis()));
                    s.executeUpdate();
                }
                var result = insert(c, user, null);
                c.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            }
        }
    }

    public Restored rotate(String token) throws SQLException {
        if (token == null || !token.matches("[A-Za-z0-9_-]{43}"))
            throw new IllegalArgumentException("재접속 세션이 만료됐습니다. 다시 로그인하세요.");
        try (var c = db.open()) {
            c.setAutoCommit(false);
            try {
                UserInfo user;
                String room;
                try (var s =
                        c.prepareStatement(
                                "SELECT u.id,u.username,u.nickname,a.room_id,a.expires_at FROM"
                                        + " auth_sessions a JOIN users u ON u.id=a.user_id WHERE"
                                        + " a.token_hash=? FOR UPDATE")) {
                    s.setString(1, hash(token));
                    try (var r = s.executeQuery()) {
                        if (!r.next()
                                || r.getTimestamp(
                                                        "expires_at",
                                                        Calendar.getInstance(
                                                                TimeZone.getTimeZone("UTC")))
                                                .getTime()
                                        <= clock.millis())
                            throw new IllegalArgumentException("재접속 세션이 만료됐습니다. 다시 로그인하세요.");
                        user =
                                new UserInfo(
                                        r.getLong("id"),
                                        r.getString("username"),
                                        r.getString("nickname"));
                        room = r.getString("room_id");
                    }
                }
                try (var s = c.prepareStatement("DELETE FROM auth_sessions WHERE token_hash=?")) {
                    s.setString(1, hash(token));
                    s.executeUpdate();
                }
                var result = new Restored(user, insert(c, user.id(), room));
                c.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            }
        }
    }

    public void room(long user, String room) throws SQLException {
        try (var c = db.open();
                var s = c.prepareStatement("UPDATE auth_sessions SET room_id=? WHERE user_id=?")) {
            s.setString(1, room);
            s.setLong(2, user);
            s.executeUpdate();
        }
    }

    public void revoke(long user) throws SQLException {
        try (var c = db.open();
                var s = c.prepareStatement("DELETE FROM auth_sessions WHERE user_id=?")) {
            s.setLong(1, user);
            s.executeUpdate();
        }
    }
}
