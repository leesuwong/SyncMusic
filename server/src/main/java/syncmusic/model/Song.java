package syncmusic.model;

/** 제어 메시지용 메타데이터. 음악 바이트는 별도 TCP 파일 연결로 전송합니다. */
public record Song(
        long id,
        String title,
        String artist,
        String fileName,
        String fileHash,
        long durationMs,
        long fileSize,
        String mimeType,
        String source,
        String externalId) {
    public Song(
            long id,
            String title,
            String artist,
            String fileName,
            String fileHash,
            long durationMs,
            long fileSize,
            String mimeType) {
        this(id, title, artist, fileName, fileHash, durationMs, fileSize, mimeType, "LOCAL", null);
    }

    public boolean online() {
        return "AUDIUS".equals(source);
    }

    public Song(
            long id,
            String title,
            String artist,
            String fileName,
            String fileHash,
            long durationMs) {
        this(id, title, artist, fileName, fileHash, durationMs, 0, null);
    }

    public boolean available() {
        return online() || fileSize > 0;
    }

    public void validate() {
        if (online() && (externalId == null || !externalId.matches("[A-Za-z0-9]{1,32}")))
            throw new IllegalArgumentException("인터넷 음악 ID가 올바르지 않습니다.");
        if (title == null
                || title.isBlank()
                || title.length() > 160
                || artist != null && artist.length() > 100
                || fileName == null
                || fileName.isBlank()
                || fileName.length() > 240
                || fileName.chars()
                        .anyMatch(c -> c == '/' || c == '\\' || Character.isISOControl(c))
                || fileHash == null
                || !fileHash.matches("[a-f0-9]{64}")
                || durationMs < 1
                || durationMs > 86_400_000)
            throw new IllegalArgumentException("음악 제목·파일명·해시·재생 길이를 확인하세요.");
    }
}
