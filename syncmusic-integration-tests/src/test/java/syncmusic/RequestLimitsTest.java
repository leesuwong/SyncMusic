package syncmusic;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import syncmusic.infrastructure.security.RequestLimits;

import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

class RequestLimitsTest {
    @Test
    void externalSettingsOverrideOnlySelectedCategory() {
        String key = "syncmusic.limit.chat.count", old = System.getProperty(key);
        System.setProperty(key, "1");
        try {
            var limits = new RequestLimits(() -> 0);
            assertTrue(limits.allow("chat:one", 10, 10000));
            assertFalse(limits.allow("chat:one", 10, 10000));
            assertTrue(limits.allow("ready:one", 20, 1000));
            assertTrue(limits.allow("ready:one", 20, 1000));
        } finally {
            if (old == null) System.clearProperty(key);
            else System.setProperty(key, old);
        }
    }

    @Test
    void slidingWindowIsAtomicAndExpires() throws Exception {
        AtomicLong now = new AtomicLong(10000);
        var limits = new RequestLimits(now::get);
        var accepted = new AtomicInteger();
        var pool = Executors.newFixedThreadPool(8);
        try {
            var tasks = new java.util.ArrayList<Future<?>>();
            for (int i = 0; i < 100; i++)
                tasks.add(
                        pool.submit(() -> {
                            if (limits.allow("user", 10, 1000)) accepted.incrementAndGet();
                        }));
            for (var task : tasks) task.get();
        } finally {
            pool.shutdownNow();
        }
        assertEquals(10, accepted.get());
        now.addAndGet(999);
        assertFalse(limits.allow("user", 10, 1000));
        now.incrementAndGet();
        assertTrue(limits.allow("user", 10, 1000));
    }

    @Test
    void loginFailuresApplyToBothIpAndAccount() {
        AtomicLong now = new AtomicLong();
        var limits = new RequestLimits(now::get);
        for (int i = 0; i < 5; i++) limits.failedLogin("same-ip", "account-" + i);
        assertTrue(limits.loginBlocked("same-ip", "new"));
        assertFalse(limits.loginBlocked("other-ip", "new"));
        for (int i = 0; i < 5; i++) limits.failedLogin("ip-" + i, "target");
        assertTrue(limits.loginBlocked("unused-ip", "TARGET"));
        now.set(300000);
        assertFalse(limits.loginBlocked("same-ip", "target"));
    }
}
