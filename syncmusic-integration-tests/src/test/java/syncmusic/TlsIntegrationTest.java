package syncmusic;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import syncmusic.network.Transport;
import syncmusic.transfer.*;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

import javax.net.ssl.*;

@Timeout(60)
class TlsIntegrationTest {
    @TempDir Path directory;
    private final Map<String, String> previous = new HashMap<>();
    private static final String PASSWORD = "test-certificate-only";

    private void property(String key, String value) {
        previous.putIfAbsent(key, System.getProperty(key));
        System.setProperty(key, value);
    }

    @AfterEach
    void restore() {
        previous.forEach((key, value) -> {
            if (value == null) System.clearProperty(key);
            else System.setProperty(key, value);
        });
    }

    private Path certificate(String name, String san, boolean expired) throws Exception {
        Path file = directory.resolve(name + ".p12");
        List<String> command =
                new ArrayList<>(
                        List.of(
                                Path.of(System.getProperty("java.home"), "bin", "keytool")
                                        .toString(),
                                "-genkeypair",
                                "-alias",
                                "server",
                                "-keyalg",
                                "RSA",
                                "-keysize",
                                "2048",
                                "-dname",
                                "CN=SyncMusic test",
                                "-ext",
                                "SAN=" + san,
                                "-validity",
                                expired ? "1" : "2",
                                "-storetype",
                                "PKCS12",
                                "-keystore",
                                file.toString(),
                                "-storepass",
                                PASSWORD,
                                "-noprompt"));
        if (expired) command.addAll(List.of("-startdate", "2020/01/01 00:00:00"));
        Process process =
                new ProcessBuilder(command)
                        .redirectErrorStream(true)
                        .redirectOutput(directory.resolve(name + ".log").toFile())
                        .start();
        assertTrue(process.waitFor(25, TimeUnit.SECONDS));
        assertEquals(
                0,
                process.exitValue(),
                new String(
                        Files.readAllBytes(directory.resolve(name + ".log")),
                        java.nio.charset.Charset.defaultCharset()));
        return file;
    }

    private Path trust(Path source, String name) throws Exception {
        var input = java.security.KeyStore.getInstance("PKCS12");
        try (var in = Files.newInputStream(source)) {
            input.load(in, PASSWORD.toCharArray());
        }
        var target = java.security.KeyStore.getInstance("PKCS12");
        target.load(null, null);
        target.setCertificateEntry("server", input.getCertificate("server"));
        Path path = directory.resolve(name + "-trust.p12");
        try (var out = Files.newOutputStream(path)) {
            target.store(out, PASSWORD.toCharArray());
        }
        assertFalse(target.isKeyEntry("server"));
        return path;
    }

    private void configure(Path server, Path trust) {
        property("syncmusic.transport", "tls");
        property("syncmusic.tls.keyStore", server.toString());
        property("syncmusic.tls.keyStorePassword", PASSWORD);
        property("syncmusic.tls.trustStore", trust.toString());
        property("syncmusic.tls.trustStorePassword", PASSWORD);
    }

    private Message until(BlockingQueue<Message> queue, String type) throws Exception {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < until) {
            Message m = queue.poll(200, TimeUnit.MILLISECONDS);
            if (m != null && m.type().equals(type)) return m;
        }
        throw new AssertionError(type + " not received");
    }

    @Test
    void publicCertificateNeedsNoPrivateKeyOrTrustStorePassword() throws Exception {
        Path key = certificate("public-only", "dns:localhost,ip:127.0.0.1", false);
        configure(key, trust(key, "public-only"));
        var store = java.security.KeyStore.getInstance("PKCS12");
        try (var in = Files.newInputStream(key)) {
            store.load(in, PASSWORD.toCharArray());
        }
        Path publicFile = directory.resolve("server.cer");
        Files.write(publicFile, store.getCertificate("server").getEncoded());
        property("syncmusic.tls.certificate", publicFile.toString());
        property("syncmusic.tls.trustStore", "not-used.p12");
        property("syncmusic.tls.trustStorePassword", "not-used");
        try (MusicServer server = new MusicServer("127.0.0.1", 0, new MemoryMusicStore())) {
            var inbox = new LinkedBlockingQueue<Message>();
            try (var client =
                    new MusicClient("localhost", server.port(), "공개 인증서", inbox::add, s -> {})) {
                assertEquals("WELCOME", until(inbox, "WELCOME").type());
            }
        }
    }

    @Test
    void verifiedTlsChatsAndBinaryUploadsDownloads() throws Exception {
        Path cert = certificate("valid", "dns:localhost,ip:127.0.0.1", false);
        configure(cert, trust(cert, "valid"));
        try (MusicServer server = new MusicServer("0.0.0.0", 0, new MemoryMusicStore())) {
            var inbox = new LinkedBlockingQueue<Message>();
            try (var client =
                    new MusicClient("localhost", server.port(), "TLS 사용자", inbox::add, s -> {})) {
                until(inbox, "WELCOME");
                client.send(Message.createRoom("TLS 음악방"));
                String room = until(inbox, "ROOM_JOINED").roomId();
                String text = "긴 한글 🎵\n" + "밤".repeat(900);
                client.send(Message.chat(text).inRoom(room));
                assertEquals(text, until(inbox, "CHAT").text());
            }
        }
        Path audio = TestDatabase.wav(directory, 1, 1200);
        var metadata = TestDatabase.metadata(audio, 1200);
        var store =
                new MemoryMusicStore() {
                    syncmusic.model.Song saved;

                    public syncmusic.model.Song upload(
                            syncmusic.model.Song song, Path path, long size, String mime)
                            throws IOException {
                        assertArrayEquals(Files.readAllBytes(audio), Files.readAllBytes(path));
                        saved =
                                new syncmusic.model.Song(
                                        1,
                                        song.title(),
                                        song.artist(),
                                        song.fileName(),
                                        song.fileHash(),
                                        song.durationMs(),
                                        size,
                                        mime,
                                        song.source(),
                                        song.externalId());
                        return saved;
                    }

                    public syncmusic.model.Song song(long id) {
                        return saved;
                    }

                    public void download(long id, OutputStream out) throws IOException {
                        Files.copy(audio, out);
                    }
                };
        try (var server = new FileTransferServer("0.0.0.0", 0, store, "test-token"::equals);
                var client =
                        new FileTransferClient(
                                "localhost",
                                server.port(),
                                "test-token",
                                directory.resolve("cache"))) {
            var saved = client.upload(metadata, audio, p -> {});
            assertArrayEquals(
                    Files.readAllBytes(audio), Files.readAllBytes(client.ensure(saved, p -> {})));
        }
    }

    @Test
    void rejectsUntrustedHostnameMismatchAndExpiredCertificates() throws Exception {
        Path valid = certificate("valid", "dns:localhost,ip:127.0.0.1", false),
                other = certificate("other", "dns:localhost", false);
        configure(valid, trust(other, "other"));
        try (var server = new MusicServer("127.0.0.1", 0, new MemoryMusicStore())) {
            assertThrows(
                    SSLHandshakeException.class,
                    () -> Transport.connect("localhost", server.port(), 5000));
        }
        Path mismatch = certificate("mismatch", "dns:wrong.invalid", false);
        configure(mismatch, trust(mismatch, "mismatch"));
        try (var server = new MusicServer("127.0.0.1", 0, new MemoryMusicStore())) {
            assertThrows(
                    SSLHandshakeException.class,
                    () -> Transport.connect("localhost", server.port(), 5000));
        }
        Path expired = certificate("expired", "dns:localhost", true);
        configure(expired, trust(expired, "expired"));
        try (var server = new MusicServer("127.0.0.1", 0, new MemoryMusicStore())) {
            assertThrows(
                    SSLHandshakeException.class,
                    () -> Transport.connect("localhost", server.port(), 5000));
        }
    }

    @Test
    void remotePlaintextIsRejectedBeforeConnecting() {
        property("syncmusic.transport", "plain");
        assertThrows(IOException.class, () -> Transport.connect("192.0.2.1", 5555, 100));
        assertThrows(IOException.class, () -> Transport.listen("0.0.0.0", 0));
    }
}
