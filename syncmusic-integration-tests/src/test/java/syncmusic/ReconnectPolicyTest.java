package syncmusic;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import syncmusic.reconnect.ReconnectPolicy;

class ReconnectPolicyTest {
    @Test
    void backoffIsCappedAndLimited() {
        var policy = new ReconnectPolicy(() -> 0.5);
        long[] expected = {1000, 2000, 4000, 8000, 16000, 30000, 30000, 30000, 30000, 30000};
        for (int attempt = 1; attempt <= 10; attempt++)
            assertEquals(expected[attempt - 1], policy.delay(attempt));
        assertThrows(IllegalArgumentException.class, () -> policy.delay(11));
        assertEquals(800, new ReconnectPolicy(() -> 0).delay(1));
        assertEquals(1200, new ReconnectPolicy(() -> 1).delay(1));
    }
}
