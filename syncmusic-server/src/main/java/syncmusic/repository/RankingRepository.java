package syncmusic.repository;

import syncmusic.model.*;

import java.sql.SQLException;
import java.time.Instant;
import java.util.List;

public interface RankingRepository {
    List<RankingItem> top10(ChartPeriod period, Instant now) throws SQLException;

    List<Song> recent(long user) throws SQLException;
}
