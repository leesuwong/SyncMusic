package syncmusic.model;

public record RankingItem(
        int rank, long songId, String title, long playCount, String artist, Song song) {
    public RankingItem(int rank, long songId, String title, long playCount) {
        this(rank, songId, title, playCount, null, null);
    }
}
