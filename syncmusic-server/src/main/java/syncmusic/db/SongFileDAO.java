package syncmusic.db;

import syncmusic.model.Song;

import java.io.*;
import java.nio.file.*;
import java.sql.*;

/** 영구 음악 저장소는 song_files입니다. 서버 임시 파일은 업로드 검증 동안만 사용합니다. */
public final class SongFileDAO {
    private final DBConnection db;

    public SongFileDAO(DBConnection db) {
        this.db = db;
    }

    public Song song(long id) throws SQLException {
        try (Connection c = db.open()) {
            return new SongDAO().find(c, id);
        }
    }

    public long maxPacket() throws SQLException {
        try (Connection c = db.open();
                PreparedStatement s = c.prepareStatement("SELECT @@max_allowed_packet");
                ResultSet r = s.executeQuery()) {
            r.next();
            return r.getLong(1);
        }
    }

    public Song upload(Song song, Path temporary, long size, String mime)
            throws SQLException, IOException {
        return upload(song, temporary, size, mime, null);
    }

    public Song upload(Song song, Path temporary, long size, String mime, Long user)
            throws SQLException, IOException {
        if (song.online()) throw new IOException("인터넷 음악은 파일 업로드로 등록할 수 없습니다.");
        if (size > maxPacket() - 1024)
            throw new IllegalArgumentException(
                    "MySQL max_allowed_packet이 부족합니다. 파일 제한보다 크게 설정하세요.");
        song.validate();
        try (Connection c = db.open()) {
            c.setAutoCommit(false);
            try {
                if (user != null) {
                    // Serialize quota checks per account, without holding a lock while receiving
                    // bytes.
                    try (var lock =
                            c.prepareStatement("SELECT id FROM users WHERE id=? FOR UPDATE")) {
                        lock.setLong(1, user);
                        try (var result = lock.executeQuery()) {
                            if (!result.next())
                                throw new IllegalArgumentException("계정을 찾을 수 없습니다.");
                        }
                    }
                    long quota =
                            Long.parseLong(
                                    System.getProperty(
                                            "syncmusic.upload.quotaBytes",
                                            System.getenv()
                                                    .getOrDefault(
                                                            "SYNCMUSIC_UPLOAD_QUOTA_BYTES",
                                                            "1073741824")));
                    try (var usage =
                            c.prepareStatement(
                                    "SELECT COALESCE(SUM(s.file_size),0) FROM user_uploads u JOIN"
                                            + " songs s ON s.id=u.song_id WHERE u.user_id=? AND"
                                            + " s.file_hash<>?")) {
                        usage.setLong(1, user);
                        usage.setString(2, song.fileHash());
                        try (var result = usage.executeQuery()) {
                            result.next();
                            if (quota < 1 || size > quota - result.getLong(1))
                                throw new IllegalArgumentException(
                                        "계정의 음악 저장 용량 한도를 초과했습니다. 서버 관리자에게 문의하세요.");
                        }
                    }
                }
                long id = new SongDAO().findOrCreate(c, song);
                try (PreparedStatement s =
                                c.prepareStatement(
                                        "INSERT IGNORE INTO song_files(song_id,file_data)"
                                                + " VALUES(?,?)");
                        InputStream in = Files.newInputStream(temporary)) {
                    s.setLong(1, id);
                    s.setBinaryStream(2, in, size);
                    s.executeUpdate();
                }
                try (PreparedStatement s =
                        c.prepareStatement("UPDATE songs SET file_size=?,mime_type=? WHERE id=?")) {
                    s.setLong(1, size);
                    s.setString(2, mime);
                    s.setLong(3, id);
                    s.executeUpdate();
                }
                if (user != null)
                    try (var ownership =
                            c.prepareStatement(
                                    "INSERT IGNORE INTO user_uploads(user_id,song_id)"
                                            + " VALUES(?,?)")) {
                        ownership.setLong(1, user);
                        ownership.setLong(2, id);
                        ownership.executeUpdate();
                    }
                Song saved = new SongDAO().find(c, id);
                c.commit();
                return saved;
            } catch (SQLException | IOException | RuntimeException e) {
                try {
                    c.rollback();
                } catch (SQLException rollback) {
                    e.addSuppressed(rollback);
                }
                throw e;
            }
        }
    }

    public void download(long id, OutputStream output) throws SQLException, IOException {
        Song song = song(id);
        if (song.online()) throw new IOException("인터넷 음악은 Audius에서 직접 재생합니다.");
        if (!song.available()) throw new FileNotFoundException("음악 파일을 다시 등록해 주세요.");
        // Connector/J가 큰 BLOB 한 행을 통째로 버퍼링하지 않도록 256 KiB씩 조회합니다.
        long offset = 0;
        while (offset < song.fileSize()) {
            int chunk = (int) Math.min(262144, song.fileSize() - offset);
            byte[] buffer;
            try (Connection c = db.open();
                    PreparedStatement s =
                            c.prepareStatement(
                                    "SELECT SUBSTRING(file_data,?,?) FROM song_files WHERE"
                                            + " song_id=?")) {
                s.setLong(1, offset + 1);
                s.setInt(2, chunk);
                s.setLong(3, id);
                try (ResultSet r = s.executeQuery()) {
                    if (!r.next()) throw new EOFException("DB 음악 파일을 찾을 수 없습니다.");
                    buffer = r.getBytes(1);
                }
            }
            if (buffer == null || buffer.length != chunk)
                throw new EOFException("DB 음악 파일 크기가 일치하지 않습니다.");
            // Release the pooled connection before waiting on a slow network client.
            output.write(buffer);
            offset += buffer.length;
        }
    }
}
