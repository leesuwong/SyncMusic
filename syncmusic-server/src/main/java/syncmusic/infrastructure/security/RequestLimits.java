package syncmusic.infrastructure.security;

import com.github.benmanes.caffeine.cache.*;

import java.time.Duration;
import java.util.*;
import java.util.function.LongSupplier;

/** Bounded sliding windows. Heartbeat and READY have their own budgets. */
public final class RequestLimits {
    private final Cache<String, ArrayDeque<Long>> windows =
            Caffeine.newBuilder()
                    .maximumSize(20000)
                    .expireAfterAccess(Duration.ofMinutes(15))
                    .build();
    private final LongSupplier now;

    private record Override(Integer count, Long millis) {}

    private final Map<String, Override> overrides = new HashMap<>();

    public RequestLimits() {
        this(System::currentTimeMillis);
    }

    public RequestLimits(LongSupplier now) {
        this.now = now;
        for (String category :
                List.of(
                        "login-ip",
                        "login-user",
                        "register",
                        "command",
                        "chat",
                        "room",
                        "online",
                        "ready",
                        "ping",
                        "upload")) {
            String count = setting(category, "count"), period = setting(category, "windowMs");
            Integer maximum = count == null ? null : Integer.valueOf(count);
            Long millis = period == null ? null : Long.valueOf(period);
            if (maximum != null && (maximum < 1 || maximum > 1000)
                    || millis != null && (millis < 1 || millis > 900000))
                throw new IllegalArgumentException("요청 제한 설정 범위: count 1~1000, windowMs 1~900000");
            overrides.put(category, new Override(maximum, millis));
        }
    }

    private String setting(String category, String key) {
        return System.getProperty(
                "syncmusic.limit." + category + "." + key,
                System.getenv(
                        "SYNCMUSIC_LIMIT_"
                                + category.replace('-', '_').toUpperCase(Locale.ROOT)
                                + "_"
                                + (key.equals("count") ? "COUNT" : "WINDOW_MS")));
    }

    private Override policy(String key) {
        return overrides.get(key.split(":", 2)[0]);
    }

    private ArrayDeque<Long> window(String key) {
        return windows.get(key, k -> new ArrayDeque<>());
    }

    private void prune(ArrayDeque<Long> list, long millis) {
        long threshold = now.getAsLong() - millis;
        while (!list.isEmpty() && list.peekFirst() <= threshold) list.removeFirst();
    }

    public boolean allow(String key, int maximum, long millis) {
        var policy = policy(key);
        if (policy != null) {
            if (policy.count() != null) maximum = policy.count();
            if (policy.millis() != null) millis = policy.millis();
        }
        var list = window(key);
        synchronized (list) {
            prune(list, millis);
            if (list.size() >= maximum) return false;
            list.addLast(now.getAsLong());
            return true;
        }
    }

    public boolean full(String key, int maximum, long millis) {
        var policy = policy(key);
        if (policy != null) {
            if (policy.count() != null) maximum = policy.count();
            if (policy.millis() != null) millis = policy.millis();
        }
        var list = window(key);
        synchronized (list) {
            prune(list, millis);
            return list.size() >= maximum;
        }
    }

    public void failedLogin(String ip, String account) {
        allow("login-ip:" + ip, 5, 300000);
        allow("login-user:" + account.toLowerCase(Locale.ROOT), 5, 300000);
    }

    public boolean loginBlocked(String ip, String account) {
        return full("login-ip:" + ip, 5, 300000)
                || full("login-user:" + account.toLowerCase(Locale.ROOT), 5, 300000);
    }

    public void check(String key, int count, long millis) {
        if (!allow(key, count, millis)) throw new LimitExceeded();
    }

    public static final class LimitExceeded extends IllegalArgumentException {
        public LimitExceeded() {
            super("요청이 너무 빠릅니다. 잠시 후 다시 시도하세요.");
        }
    }
}
