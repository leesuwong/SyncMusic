package syncmusic;

import java.util.List;

/** Caller serializes access. Playback is an anchor plus monotonic elapsed time. */
final class Room {
    private String track, title;
    private long duration, position, anchor, revision;
    private boolean playing;

    boolean ended(long now) {
        return playing && positionAt(now) >= duration;
    }

    void clear(long now) {
        track = null;
        title = null;
        duration = 0;
        position = 0;
        playing = false;
        anchor = now;
        revision++;
    }

    long positionAt(long now) {
        return Math.min(duration, position + (playing ? Math.max(0, now - anchor) : 0));
    }

    void apply(Message m, long now) {
        switch (m.type()) {
            case "TRACK" -> {
                if (m.track() == null
                        || !m.track().matches("[a-f0-9]{64}")
                        || m.title() == null
                        || m.title().isBlank()
                        || m.title().length() > 240
                        || m.duration() < 1
                        || m.duration() > 86_400_000)
                    throw new IllegalArgumentException("올바른 곡 정보가 아닙니다.");
                track = m.track();
                title = m.title();
                duration = m.duration();
                position = 0;
                playing = false;
            }
            case "PLAY", "PAUSE", "SEEK" -> {
                if (track == null) throw new IllegalArgumentException("먼저 곡을 선택하세요.");
                position = positionAt(now);
                if (m.type().equals("PLAY")) {
                    if (position >= duration) position = 0;
                    playing = true;
                }
                if (m.type().equals("PAUSE")) playing = false;
                if (m.type().equals("SEEK"))
                    position = Math.max(0, Math.min(duration, m.position()));
            }
            default -> throw new IllegalArgumentException("지원하지 않는 명령입니다.");
        }
        anchor = now;
        revision++;
    }

    Message snapshot(long now, List<String> users) {
        long current = positionAt(now);
        if (playing && current >= duration) {
            position = duration;
            playing = false;
            anchor = now;
            revision++;
        }
        return new Message(
                "STATE",
                null,
                track,
                title,
                duration,
                current,
                playing,
                revision,
                now,
                0,
                null,
                List.copyOf(users));
    }
}
