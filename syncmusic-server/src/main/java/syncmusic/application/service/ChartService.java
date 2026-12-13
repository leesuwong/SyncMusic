package syncmusic.application.service;

import com.github.benmanes.caffeine.cache.*;

import syncmusic.model.*;
import syncmusic.repository.RankingRepository;

import java.sql.SQLException;
import java.time.*;
import java.util.List;

/** A day/week boundary is part of the key, so a still-live TTL cannot cross periods. */
public final class ChartService {
    private record Key(ChartPeriod period, Instant start) {}

    private final RankingRepository repository;
    private final Clock clock;
    private final Cache<Key, List<RankingItem>> charts =
            Caffeine.newBuilder()
                    .maximumSize(16)
                    .expireAfterWrite(Duration.ofSeconds(15))
                    .recordStats()
                    .build();

    public ChartService(RankingRepository repository) {
        this(repository, Clock.systemUTC());
    }

    public ChartService(RankingRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    public synchronized List<RankingItem> top10(ChartPeriod period) throws SQLException {
        Instant now = clock.instant();
        Key key = new Key(period, period.start(now));
        var result = charts.getIfPresent(key);
        if (result == null) {
            result = List.copyOf(repository.top10(period, now));
            charts.put(key, result);
        }
        return result;
    }

    public synchronized void invalidate() {
        charts.invalidateAll();
    }

    public void bindMetrics(io.micrometer.core.instrument.MeterRegistry registry) {
        io.micrometer.core.instrument.binder.cache.CaffeineCacheMetrics.monitor(
                registry, charts, "charts");
    }

    public com.github.benmanes.caffeine.cache.stats.CacheStats stats() {
        return charts.stats();
    }
}
