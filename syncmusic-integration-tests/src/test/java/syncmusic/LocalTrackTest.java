package syncmusic;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.*;

class LocalTrackTest {
    @TempDir Path temp;

    @Test
    void identifiesContentInsteadOfFilename() throws Exception {
        Path a = Files.writeString(temp.resolve("a.wav"), "same"),
                b = Files.writeString(temp.resolve("b.wav"), "same");
        assertEquals(LocalTrack.read(a).hash(), LocalTrack.read(b).hash());
        Files.writeString(b, "different");
        assertNotEquals(LocalTrack.read(a).hash(), LocalTrack.read(b).hash());
    }
}
