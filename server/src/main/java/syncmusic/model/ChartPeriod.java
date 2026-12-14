package syncmusic.model;

import java.time.*;
import java.time.temporal.TemporalAdjusters;

public enum ChartPeriod {
    DAY,
    WEEK,
    ALL;

    public Instant start(Instant now) {
        var day = now.atZone(ZoneId.of("Asia/Seoul")).toLocalDate();
        return this == ALL
                ? Instant.EPOCH
                : (this == WEEK
                                ? day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                                : day)
                        .atStartOfDay(ZoneId.of("Asia/Seoul"))
                        .toInstant();
    }
}
