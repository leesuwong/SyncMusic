package syncmusic.model;

public record EmailResult(
        boolean ok, String message, String challenge, String grant, long expiresAt, long retryAt) {
    @Override
    public String toString() {
        return "EmailResult[redacted]";
    }
}
