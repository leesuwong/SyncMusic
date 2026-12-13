package syncmusic.model;

public record UserPlaylist(long id, String name, int songCount) {
    @Override
    public String toString() {
        return name + " · " + songCount + "곡";
    }
}
