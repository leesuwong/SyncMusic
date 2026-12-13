package syncmusic;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import syncmusic.model.*;
import syncmusic.network.*;
import syncmusic.repository.InMemoryRoomRepository;

import java.io.*;
import java.util.*;
import java.util.stream.IntStream;

class ProtocolSafetyTest {
    @Test
    void playlistContributorsUseExistingEnvelopeFields() throws Exception {
        var items = List.of(new PlaylistItem(17, song(1), 0));
        var message = Message.playlist(items, List.of("추가한 사람 🎵"));
        var bytes = new ByteArrayOutputStream();
        Wire.write(new DataOutputStream(bytes), message);
        var decoded = Wire.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
        assertEquals(items, decoded.playlist());
        assertEquals(List.of("추가한 사람 🎵"), decoded.users());
        var json =
                new com.fasterxml.jackson.databind.ObjectMapper()
                        .readTree(
                                new com.fasterxml.jackson.databind.ObjectMapper()
                                        .writeValueAsBytes(Envelope.of(message)));
        assertEquals(6, json.path("protocolVersion").asInt());
        assertEquals(3, json.path("payload").path("playlist").get(0).size());
    }

    @Test
    void rejectsVersionAndCorrelationMismatch() throws Exception {
        Message message = Message.chat("안녕하세요 🎵").identified();
        for (Envelope invalid :
                List.of(
                        new Envelope(5, message.requestId(), null, 0, 0, message),
                        new Envelope(6, "different", null, 0, 0, message),
                        new Envelope(6, message.requestId(), null, 7, 0, message))) {
            byte[] json =
                    new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsBytes(invalid);
            var bytes = new ByteArrayOutputStream();
            var out = new DataOutputStream(bytes);
            out.writeInt(json.length);
            out.write(json);
            assertThrows(
                    IOException.class,
                    () ->
                            Wire.read(
                                    new DataInputStream(
                                            new ByteArrayInputStream(bytes.toByteArray()))));
        }
    }

    @Test
    void messageCopiesPreserveResumeAndChatIdentity() throws Exception {
        var credential = new ResumeSession("test-resume-token", 123456789, "room");
        Message original =
                Message.chatEvent("작성자", "음악", new UserInfo(1, "user", "작성자"), null)
                        .withResume(credential);
        Message copy =
                original.withRoom("room", "방")
                        .correlated(UUID.randomUUID().toString())
                        .collection(8)
                        .identified();
        assertEquals(credential, copy.resumeSession());
        assertEquals(original.messageId(), copy.messageId());
        var bytes = new ByteArrayOutputStream();
        Wire.write(new DataOutputStream(bytes), copy);
        assertEquals(
                copy,
                Wire.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()))));
    }

    @Test
    void inMemoryRepositoryRollsBackOverflowAndRejectsStaleSettings() {
        var repository = new InMemoryRoomRepository();
        var room = repository.create("테스트", 1L);
        repository.save(room);
        assertThrows(IllegalArgumentException.class, () -> repository.save(room));
        var songs = IntStream.range(0, 99).mapToObj(i -> song(i)).toList();
        repository.add(room.id(), songs, 1L);
        assertThrows(
                IllegalArgumentException.class,
                () -> repository.add(room.id(), List.of(song(99), song(100)), 1L));
        assertEquals(99, repository.playlist(room.id()).size());
    }

    @Test
    void clearingQueueDropsPreviousSessionHistory() {
        var queue = new syncmusic.playback.PlaybackQueue();
        queue.reconcile(List.of(1L, 2L));
        queue.select(1);
        queue.select(2);
        queue.clear();
        queue.reconcile(List.of(1L, 2L));
        queue.select(2);
        assertEquals(0, queue.previous());
    }

    private Song song(int id) {
        return new Song(id + 1, "곡 " + id, null, "song.wav", String.format("%064x", id), 1000);
    }
}
