package syncmusic;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import java.io.*;

class WireTest {
    @Test
    void unicodeAndNewlinesRoundTrip() throws Exception {
        var bytes = new ByteArrayOutputStream();
        Message m = Message.chat("안녕\n음악 🎵");
        Wire.write(new DataOutputStream(bytes), m);
        assertEquals(
                m, Wire.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()))));
    }

    @Test
    void rejectsOversizedAndNegativeFrames() throws Exception {
        for (int size : new int[] {-1, 0, Wire.MAX_FRAME + 1}) {
            var bytes = new ByteArrayOutputStream();
            new DataOutputStream(bytes).writeInt(size);
            assertThrows(
                    IOException.class,
                    () ->
                            Wire.read(
                                    new DataInputStream(
                                            new ByteArrayInputStream(bytes.toByteArray()))));
        }
    }

    @Test
    void rejectsTruncationAndInvalidJson() {
        assertThrows(
                IOException.class,
                () ->
                        Wire.read(
                                new DataInputStream(
                                        new ByteArrayInputStream(new byte[] {0, 0, 0, 5, 1}))));
        assertThrows(
                IOException.class,
                () ->
                        Wire.read(
                                new DataInputStream(
                                        new ByteArrayInputStream(new byte[] {0, 0, 0, 1, 0}))));
    }
}
