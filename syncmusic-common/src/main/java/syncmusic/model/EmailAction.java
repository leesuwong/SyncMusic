package syncmusic.model;

public record EmailAction(
        String action,
        String purpose,
        String username,
        String email,
        String code,
        String grant,
        String password,
        String nickname,
        String challenge) {
    @Override
    public String toString() {
        return "EmailAction[redacted]";
    }
}
