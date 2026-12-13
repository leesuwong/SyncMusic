package syncmusic;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.junit.jupiter.api.Test;

import syncmusic.online.AudiusClient;

class AudiusClientTest {
    static ObjectNode track() throws Exception {
        return (ObjectNode)
                new ObjectMapper()
                        .readTree(
                                """
                                {"id":"ng9rl","title":"Internet music","duration":334,"user":{"name":"Artist"},
                                 "is_streamable":true,"is_available":true,"access":{"stream":true},"stream_conditions":null}
                                """);
    }

    @Test
    void parsesStableIdentityAndSeparatesMetadataFromFileBytes() throws Exception {
        var song = AudiusClient.parse(track());
        assertTrue(song.online());
        assertTrue(song.available());
        assertEquals(0, song.fileSize());
        assertEquals(334000, song.durationMs());
        assertEquals(song.fileHash(), AudiusClient.parse(track()).fileHash());
        var copy =
                new ObjectMapper()
                        .readValue(
                                new ObjectMapper().writeValueAsString(song),
                                syncmusic.model.Song.class);
        assertEquals(song, copy);
    }

    @Test
    void rejectsRestrictedUnavailableAndDisallowedTracks() throws Exception {
        for (String key : new String[] {"is_available", "is_streamable"}) {
            var n = track();
            n.put(key, false);
            assertThrows(IllegalArgumentException.class, () -> AudiusClient.parse(n));
        }
        var gated = track();
        gated.putObject("stream_conditions").put("follow_user_id", 12);
        assertThrows(IllegalArgumentException.class, () -> AudiusClient.parse(gated));
        var denied = track();
        ((ObjectNode) denied.get("access")).put("stream", false);
        assertThrows(IllegalArgumentException.class, () -> AudiusClient.parse(denied));
    }

    @Test
    void rejectsPathInjectionAndInvalidDuration() throws Exception {
        var n = track();
        n.put("id", "../users");
        assertThrows(IllegalArgumentException.class, () -> AudiusClient.parse(n));
        var bad = track();
        bad.put("duration", 0);
        assertThrows(IllegalArgumentException.class, () -> AudiusClient.parse(bad));
    }

    @Test
    void validatesQueriesBeforeMakingNetworkRequests() {
        assertThrows(IllegalArgumentException.class, () -> new AudiusClient().search(" "));
        assertThrows(
                IllegalArgumentException.class, () -> new AudiusClient().search("a".repeat(121)));
    }
}
