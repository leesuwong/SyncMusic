package syncmusic.model;

public record RoomRecord(
        String id,
        String name,
        Long ownerId,
        String ownerName,
        boolean everyoneControls,
        boolean shuffle,
        String repeatMode,
        long revision) {}
