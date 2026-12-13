package syncmusic;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import java.io.*;

class ChatPolicyTest {
    @Test
    void emojiUsesCodePointsAndNeverTruncates() {
        ChatPolicy.validate("🎵".repeat(1000));
        assertThrows(IllegalArgumentException.class, () -> ChatPolicy.validate("한".repeat(1001)));
        assertThrows(IllegalArgumentException.class, () -> ChatPolicy.validate("\uD800"));
    }

    @Test
    void fragmentedAndCoalescedUnicodeFramesRemainWhole() throws Exception {
        String body = "닉네임 🎵\n" + "가나다https://example.com/".repeat(30);
        var bytes = new ByteArrayOutputStream();
        var out = new DataOutputStream(bytes);
        for (int i = 0; i < 20; i++) Wire.write(out, Message.chat(body + i));
        var fragmented =
                new FilterInputStream(new ByteArrayInputStream(bytes.toByteArray())) {
                    @Override
                    public int read(byte[] b, int off, int len) throws IOException {
                        return super.read(b, off, Math.min(3, len));
                    }
                };
        var in = new DataInputStream(fragmented);
        for (int i = 0; i < 20; i++) assertEquals(body + i, Wire.read(in).text());
        assertEquals(-1, in.read());
    }
}
