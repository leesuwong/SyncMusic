package syncmusic.network;

import syncmusic.Message;

/** Stable transport metadata, independent from payload DTOs and monotonic playback clocks. */
public record Envelope(
        int protocolVersion,
        String requestId,
        ErrorCode errorCode,
        long revision,
        long timestamp,
        Message payload) {
    public static final int VERSION = 6;

    public static Envelope of(Message message) {
        ErrorCode error = null;
        if ("ERROR".equals(message.type())) {
            try {
                error = ErrorCode.valueOf(message.name());
            } catch (IllegalArgumentException | NullPointerException e) {
                error = ErrorCode.INVALID_REQUEST;
            }
        }
        return new Envelope(
                VERSION,
                message.requestId(),
                error,
                message.revision(),
                System.currentTimeMillis(),
                message);
    }
}
