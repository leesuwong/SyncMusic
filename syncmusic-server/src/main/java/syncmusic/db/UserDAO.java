package syncmusic.db;

import syncmusic.model.UserInfo;

import java.sql.*;

public final class UserDAO {
    private final DBConnection db;
    private static final String DUMMY_HASH =
            PasswordHash.create("unavailable-account-timing-check");

    public UserDAO(DBConnection db) {
        this.db = db;
    }

    public UserInfo register(String username, String password, String nickname)
            throws SQLException {
        return registerVerified(username, password, nickname, null);
    }

    public UserInfo registerVerified(
            String username, String password, String nickname, String email) throws SQLException {
        if (username == null || !username.matches("[a-zA-Z0-9_.-]{3,32}"))
            throw new IllegalArgumentException("아이디는 영문·숫자·_.- 3~32자입니다.");
        if (nickname == null || nickname.isBlank() || !nickname.matches("[^\\p{Cntrl}]{1,24}"))
            throw new IllegalArgumentException("닉네임은 1~24자입니다.");
        String hash = PasswordHash.create(password);
        try (Connection c = db.open()) {
            c.setAutoCommit(false);
            try {
                long id;
                try (PreparedStatement s =
                        c.prepareStatement(
                                "INSERT INTO"
                                    + " users(username,password_hash,nickname,email,email_verified_at)"
                                    + " VALUES(?,?,?,?,?)",
                                Statement.RETURN_GENERATED_KEYS)) {
                    s.setString(1, username);
                    s.setString(2, hash);
                    s.setString(3, nickname.strip());
                    s.setString(4, email);
                    s.setTimestamp(
                            5, email == null ? null : new Timestamp(System.currentTimeMillis()));
                    s.executeUpdate();
                    try (ResultSet r = s.getGeneratedKeys()) {
                        if (!r.next()) throw new SQLException("사용자 생성 실패");
                        id = r.getLong(1);
                    }
                }
                try (PreparedStatement s =
                        c.prepareStatement("INSERT INTO playlists(user_id,name) VALUES(?,?)")) {
                    for (String name : new String[] {"내 음악", "좋아하는 곡"}) {
                        s.setLong(1, id);
                        s.setString(2, name);
                        s.addBatch();
                    }
                    s.executeBatch();
                }
                c.commit();
                return new UserInfo(id, username, nickname.strip());
            } catch (SQLException e) {
                c.rollback();
                if (e.getErrorCode() == 1062)
                    throw new IllegalArgumentException("이미 사용 중인 아이디입니다.");
                throw e;
            }
        }
    }

    public long verifiedUser(String username, String email) throws SQLException {
        try (var c = db.open();
                var s =
                        c.prepareStatement(
                                "SELECT id FROM users WHERE username=? AND email=? AND"
                                    + " email_verified_at IS NOT NULL")) {
            s.setString(1, username);
            s.setString(2, email);
            try (var r = s.executeQuery()) {
                return r.next() ? r.getLong(1) : 0;
            }
        }
    }

    public void verifyEmail(long user, String email) throws SQLException {
        try (var c = db.open();
                var s =
                        c.prepareStatement(
                                "UPDATE users SET email=?,email_verified_at=CURRENT_TIMESTAMP WHERE"
                                    + " id=?")) {
            s.setString(1, email);
            s.setLong(2, user);
            if (s.executeUpdate() != 1) throw new IllegalArgumentException("요청을 확인하세요.");
        }
    }

    public void resetPassword(long user, String email, String password) throws SQLException {
        String hash = PasswordHash.create(password);
        try (var c = db.open()) {
            c.setAutoCommit(false);
            try {
                try (var s =
                        c.prepareStatement(
                                "UPDATE users SET password_hash=? WHERE id=? AND email=? AND"
                                    + " email_verified_at IS NOT NULL")) {
                    s.setString(1, hash);
                    s.setLong(2, user);
                    s.setString(3, email);
                    if (s.executeUpdate() != 1) throw new IllegalArgumentException("요청을 확인하세요.");
                }
                try (var s = c.prepareStatement("DELETE FROM auth_sessions WHERE user_id=?")) {
                    s.setLong(1, user);
                    s.executeUpdate();
                }
                c.commit();
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            }
        }
    }

    public UserInfo nickname(long user, String nickname) throws SQLException {
        if (nickname == null || nickname.isBlank() || !nickname.matches("[^\\p{Cntrl}]{1,24}"))
            throw new IllegalArgumentException("닉네임은 1~24자입니다.");
        try (var c = db.open();
                var s = c.prepareStatement("UPDATE users SET nickname=? WHERE id=?")) {
            s.setString(1, nickname.strip());
            s.setLong(2, user);
            if (s.executeUpdate() != 1) throw new IllegalArgumentException("계정을 확인하세요.");
        }
        return find(user);
    }

    private UserInfo find(long user) throws SQLException {
        try (var c = db.open();
                var s = c.prepareStatement("SELECT username,nickname FROM users WHERE id=?")) {
            s.setLong(1, user);
            try (var r = s.executeQuery()) {
                if (!r.next()) throw new IllegalArgumentException("계정을 확인하세요.");
                return new UserInfo(user, r.getString(1), r.getString(2));
            }
        }
    }

    public UserInfo password(long user, String current, String next) throws SQLException {
        String existing;
        try (var c = db.open();
                var s = c.prepareStatement("SELECT password_hash FROM users WHERE id=?")) {
            s.setLong(1, user);
            try (var r = s.executeQuery()) {
                if (!r.next()) throw new IllegalArgumentException("계정을 확인하세요.");
                existing = r.getString(1);
            }
        }
        if (!PasswordHash.verify(current, existing))
            throw new IllegalArgumentException("현재 비밀번호를 확인하세요.");
        String replacement = PasswordHash.create(next);
        try (var c = db.open()) {
            c.setAutoCommit(false);
            try {
                try (var s =
                        c.prepareStatement(
                                "UPDATE users SET password_hash=? WHERE id=? AND"
                                        + " password_hash=?")) {
                    s.setString(1, replacement);
                    s.setLong(2, user);
                    s.setString(3, existing);
                    if (s.executeUpdate() != 1)
                        throw new IllegalArgumentException("계정이 변경되었습니다. 다시 시도하세요.");
                }
                try (var s = c.prepareStatement("DELETE FROM auth_sessions WHERE user_id=?")) {
                    s.setLong(1, user);
                    s.executeUpdate();
                }
                c.commit();
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            }
        }
        return find(user);
    }

    public UserInfo login(String username, String password) throws SQLException {
        UserInfo user = null;
        String hash = null;
        try (Connection c = db.open();
                PreparedStatement s =
                        c.prepareStatement(
                                "SELECT id,username,nickname,password_hash FROM users WHERE"
                                        + " username=?")) {
            s.setString(1, username);
            try (ResultSet r = s.executeQuery()) {
                if (r.next()) {
                    hash = r.getString("password_hash");
                    user =
                            new UserInfo(
                                    r.getLong("id"),
                                    r.getString("username"),
                                    r.getString("nickname"));
                }
            }
        }
        // Expensive password work does not occupy a pooled database connection.
        boolean valid = PasswordHash.verify(password, hash == null ? DUMMY_HASH : hash);
        if (user == null || !valid) throw new IllegalArgumentException("아이디 또는 비밀번호를 확인하세요.");
        if (PasswordHash.needsUpgrade(hash)) {
            String upgraded = PasswordHash.create(password);
            try (Connection c = db.open();
                    PreparedStatement s =
                            c.prepareStatement(
                                    "UPDATE users SET password_hash=? WHERE id=? AND"
                                            + " password_hash=?")) {
                s.setString(1, upgraded);
                s.setLong(2, user.id());
                s.setString(3, hash);
                s.executeUpdate();
            }
        }
        return user;
    }
}
