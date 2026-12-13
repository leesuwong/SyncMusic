package syncmusic;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.Test;

import syncmusic.application.service.ChartService;
import syncmusic.model.*;
import syncmusic.repository.RankingRepository;

import java.time.*;
import java.util.List;

class ChartServiceTest {
    @Test
    void seoulDayAndMondayBoundaries() {
        var sunday = Instant.parse("2026-11-22T14:59:59Z");
        var monday = sunday.plusSeconds(1);
        assertEquals(Instant.parse("2026-11-21T15:00:00Z"), ChartPeriod.DAY.start(sunday));
        assertEquals(Instant.parse("2026-11-15T15:00:00Z"), ChartPeriod.WEEK.start(sunday));
        assertEquals(Instant.parse("2026-11-22T15:00:00Z"), ChartPeriod.WEEK.start(monday));
    }

    @Test
    void cachesInvalidatesAndDoesNotReuseYesterdayAtMidnight() throws Exception {
        var repo = mock(RankingRepository.class);
        var clock = mock(Clock.class);
        Instant before = Instant.parse("2026-11-25T14:59:59Z"), after = before.plusSeconds(1);
        when(clock.instant()).thenReturn(before);
        when(repo.top10(any(), any())).thenReturn(List.of());
        var service = new ChartService(repo, clock);
        service.top10(ChartPeriod.DAY);
        service.top10(ChartPeriod.DAY);
        verify(repo, times(1)).top10(ChartPeriod.DAY, before);
        when(clock.instant()).thenReturn(after);
        service.top10(ChartPeriod.DAY);
        verify(repo).top10(ChartPeriod.DAY, after);
        service.invalidate();
        service.top10(ChartPeriod.DAY);
        verify(repo, times(2)).top10(ChartPeriod.DAY, after);
        assertEquals(1, service.stats().hitCount());
    }
}
