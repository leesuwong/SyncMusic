package syncmusic;

import java.nio.charset.StandardCharsets;

/** UTF-16 길이가 아닌 유니코드 코드 포인트로 채팅 제한을 검사합니다. */
public final class ChatPolicy {
    private ChatPolicy() {}

    public static int maxCharacters() {
        return Math.max(
                1,
                Math.min(
                        10000,
                        Integer.parseInt(
                                System.getProperty(
                                        "syncmusic.chat.maxCharacters",
                                        System.getenv()
                                                .getOrDefault(
                                                        "SYNCMUSIC_CHAT_MAX_CHARACTERS",
                                                        "1000")))));
    }

    public static void validate(String text) {
        if (text == null || text.isBlank()) throw new IllegalArgumentException("메시지를 입력하세요.");
        if (text.codePointCount(0, text.length()) > maxCharacters())
            throw new IllegalArgumentException("채팅은 최대 " + maxCharacters() + "자까지 보낼 수 있습니다.");
        if (text.getBytes(StandardCharsets.UTF_8).length > 48000)
            throw new IllegalArgumentException("채팅의 UTF-8 데이터가 너무 큽니다.");
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isHighSurrogate(c)) {
                if (i + 1 >= text.length() || !Character.isLowSurrogate(text.charAt(++i)))
                    throw new IllegalArgumentException("올바르지 않은 문자입니다.");
            } else if (Character.isLowSurrogate(c)
                    || (Character.isISOControl(c) && c != '\n' && c != '\r' && c != '\t'))
                throw new IllegalArgumentException("사용할 수 없는 제어 문자입니다.");
        }
    }
}
