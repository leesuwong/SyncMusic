package syncmusic;

/** Public lobby metadata. Music state and chat remain private to room members. */
public record RoomInfo(
        String id,
        String name,
        int members,
        Long ownerId,
        String ownerName,
        boolean everyoneControls,
        boolean shuffle,
        String repeatMode,
        long revision,
        java.util.List<syncmusic.model.RoomMember> participants,
        String currentTitle) {
    public RoomInfo(String id, String name, int members) {
        this(id, name, members, null, null, false, false, "OFF", 0, java.util.List.of(), null);
    }

    @Override
    public String toString() {
        return name + "  ·  " + members + "명";
    }
}
