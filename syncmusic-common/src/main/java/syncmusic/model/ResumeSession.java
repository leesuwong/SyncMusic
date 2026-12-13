package syncmusic.model;

/** Kept only in client memory; distinct from the binary file channel credential. */
public record ResumeSession(String token, long expiresAt, String roomId) {}
