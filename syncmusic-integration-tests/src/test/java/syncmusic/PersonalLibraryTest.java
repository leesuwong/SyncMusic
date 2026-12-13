package syncmusic;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.*;

class PersonalLibraryTest {
    @TempDir Path directory;

    @Test
    void collectionProfileAndVolumeSurviveRestartAndRemovalDoesNotDeleteAudio() throws Exception {
        Path file = directory.resolve("library.json"), music = directory.resolve("night.wav");
        Files.writeString(music, "fixture");
        LocalTrack track = LocalTrack.read(music);
        PersonalLibrary first = new PersonalLibrary(file);
        first.tracks.put(track.hash(), track);
        first.create("밤 산책");
        first.playlists.get("밤 산책").add(track.hash());
        first.favorites.add(track.hash());
        first.volume = .35;
        first.nickname = "달";
        first.save();
        PersonalLibrary next = new PersonalLibrary(file);
        next.load();
        assertEquals(track, next.tracks.get(track.hash()));
        assertEquals(.35, next.volume);
        assertEquals("달", next.nickname);
        assertTrue(next.favorites.contains(track.hash()));
        next.rename("밤 산책", "늦은 밤");
        assertEquals(1, next.playlists.get("늦은 밤").size());
        next.removeTrack(track.hash());
        assertTrue(next.favorites.isEmpty());
        assertTrue(next.playlists.get("늦은 밤").isEmpty());
        assertTrue(Files.exists(music));
    }

    @Test
    void validatesNamesAndDuplicateRenameKeepsBothPlaylists() {
        PersonalLibrary data = new PersonalLibrary(directory.resolve("data.json"));
        data.create("하나");
        data.create("둘");
        assertThrows(IllegalArgumentException.class, () -> data.create("전체 음악"));
        assertThrows(IllegalArgumentException.class, () -> data.create(" "));
        assertThrows(IllegalArgumentException.class, () -> data.rename("하나", "둘"));
        assertEquals(2, data.playlists.size());
        assertTrue(data.playlists.containsKey("하나"));
    }

    @Test
    void corruptDataIsPreservedInsteadOfOverwritten() throws Exception {
        Path file = directory.resolve("library.json");
        Files.writeString(file, "broken data");
        PersonalLibrary data = new PersonalLibrary(file);
        assertThrows(java.io.IOException.class, data::load);
        assertThrows(java.io.IOException.class, data::save);
        assertEquals("broken data", Files.readString(file));
    }
}
