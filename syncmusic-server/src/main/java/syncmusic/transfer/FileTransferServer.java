package syncmusic.transfer;

import com.fasterxml.jackson.databind.ObjectMapper;

import syncmusic.db.MusicStore;
import syncmusic.model.Song;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.sql.SQLException;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Predicate;

/** 제어 메시지와 분리된 TCP 파일 연결. 세션 토큰은 로그인한 제어 연결에 종속됩니다. */
public final class FileTransferServer implements AutoCloseable {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final ServerSocket listener;
    private final MusicStore store;
    private final java.util.function.Function<String, Long> authenticatedUser;
    private final syncmusic.infrastructure.security.RequestLimits limits;
    private final ConcurrentHashMap<Long, Integer> active = new ConcurrentHashMap<>();
    private final ScheduledExecutorService deadlines = Executors.newSingleThreadScheduledExecutor();
    private final Set<Socket> sockets = ConcurrentHashMap.newKeySet();
    private final ExecutorService acceptor = Executors.newSingleThreadExecutor();
    private final ThreadPoolExecutor workers =
            new ThreadPoolExecutor(4, 4, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(8));
    private volatile boolean closed;
    private volatile io.micrometer.core.instrument.MeterRegistry metrics;

    public void bindMetrics(io.micrometer.core.instrument.MeterRegistry registry) {
        metrics = registry;
        registry.gauge("syncmusic.file.active", sockets, java.util.Set::size);
        registry.gauge("syncmusic.file.queue", workers, executor -> executor.getQueue().size());
    }

    private void transferred(String operation, long bytes, long started) {
        var registry = metrics;
        if (registry == null) return;
        registry.counter("syncmusic.file.bytes", "operation", operation).increment(bytes);
        registry.timer("syncmusic.file.transfer", "operation", operation)
                .record(System.nanoTime() - started, TimeUnit.NANOSECONDS);
    }

    public FileTransferServer(String host, int port, MusicStore store, Predicate<String> authorized)
            throws IOException {
        this(
                host,
                port,
                store,
                token -> authorized.test(token) ? 1L : null,
                new syncmusic.infrastructure.security.RequestLimits());
    }

    public FileTransferServer(
            String host,
            int port,
            MusicStore store,
            java.util.function.Function<String, Long> authenticatedUser,
            syncmusic.infrastructure.security.RequestLimits limits)
            throws IOException {
        this.store = store;
        this.authenticatedUser = authenticatedUser;
        this.limits = limits;
        listener = syncmusic.network.Transport.listen(host, port);
        acceptor.execute(this::accept);
    }

    public int port() {
        return listener.getLocalPort();
    }

    private void accept() {
        while (!closed)
            try {
                Socket socket = listener.accept();
                socket.setSoTimeout(20000);
                sockets.add(socket);
                try {
                    workers.execute(() -> handle(socket));
                } catch (RejectedExecutionException e) {
                    sockets.remove(socket);
                    socket.close();
                }
            } catch (IOException e) {
                if (!closed) System.err.println("파일 연결 오류: " + e.getClass().getSimpleName());
            }
    }

    private void handle(Socket socket) {
        long started = System.nanoTime();
        Path temporary = null;
        boolean binaryStarted = false;
        Long owner = null;
        ScheduledFuture<?> deadline =
                deadlines.schedule(
                        () -> {
                            try {
                                socket.close();
                            } catch (IOException ignored) {
                            }
                        },
                        120,
                        TimeUnit.SECONDS);
        try (socket;
                DataInputStream in =
                        new DataInputStream(new BufferedInputStream(socket.getInputStream()));
                DataOutputStream out =
                        new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()))) {
            try {
                syncmusic.network.Transport.handshake(socket);
                if (!in.readUTF().equals("SMF2")) throw new IOException("파일 프로토콜 버전이 다릅니다.");
                String operation = in.readUTF(), token = in.readUTF();
                Long user = authenticatedUser.apply(token);
                if (user == null) throw new IOException("로그인이 필요하거나 세션이 만료됐습니다.");
                active.compute(
                        user,
                        (key, count) -> {
                            if (count != null && count >= 2)
                                throw new IllegalArgumentException("파일 전송은 계정당 2개까지 가능합니다.");
                            return count == null ? 1 : count + 1;
                        });
                owner = user;
                switch (operation) {
                    case "UPLOAD" -> {
                        limits.check("upload:" + user, 5, 60000);
                        String json = in.readUTF();
                        if (json.length() > 8192) throw new IOException("음악 정보가 너무 깁니다.");
                        Song song = JSON.readValue(json, Song.class);
                        song.validate();
                        long size = in.readLong();
                        AudioFiles.validSize(size);
                        temporary = Files.createTempFile("syncmusic-upload-", ".part");
                        String hash;
                        try (OutputStream target = Files.newOutputStream(temporary)) {
                            hash = AudioFiles.copy(in, target, size, n -> {});
                        }
                        if (!hash.equals(song.fileHash()))
                            throw new IOException("파일 SHA-256 해시가 일치하지 않습니다.");
                        if (authenticatedUser.apply(token) == null)
                            throw new IOException("전송 중 로그인이 종료됐습니다.");
                        String mime = AudioFiles.verify(temporary, song.fileName());
                        Song saved = store.uploadForUser(user, song, temporary, size, mime);
                        transferred("upload", size, started);
                        out.writeUTF("OK");
                        out.writeUTF(JSON.writeValueAsString(saved));
                        out.flush();
                    }
                    case "DOWNLOAD" -> {
                        long id = in.readLong();
                        Song song = store.song(id);
                        if (!song.available()) throw new IOException("이 곡의 음악 파일을 다시 등록해 주세요.");
                        AudioFiles.validSize(song.fileSize());
                        out.writeUTF("OK");
                        out.writeUTF(JSON.writeValueAsString(song));
                        out.writeLong(song.fileSize());
                        out.flush();
                        binaryStarted = true;
                        store.download(id, out);
                        out.flush();
                        transferred("download", song.fileSize(), started);
                    }
                    default -> throw new IOException("지원하지 않는 파일 요청입니다.");
                }
            } catch (SQLException | IOException | IllegalArgumentException e) {
                if (metrics != null) metrics.counter("syncmusic.file.errors").increment();
                if (!binaryStarted) {
                    out.writeUTF("ERROR");
                    out.writeUTF(
                            e instanceof SQLException
                                    ? "DB 파일 처리 실패. MySQL 상태와 max_allowed_packet을 확인하세요."
                                    : Objects.toString(e.getMessage(), "파일 전송 실패"));
                    out.flush();
                }
            }
        } catch (IOException ignored) {
        } finally {
            deadline.cancel(false);
            if (owner != null)
                active.computeIfPresent(owner, (key, count) -> count <= 1 ? null : count - 1);
            sockets.remove(socket);
            if (temporary != null)
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException e) {
                    System.err.println("임시 업로드 파일 정리 실패");
                }
        }
    }

    public void close() {
        closed = true;
        try {
            listener.close();
        } catch (IOException ignored) {
        }
        for (Socket socket : sockets)
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        acceptor.shutdownNow();
        workers.shutdownNow();
        deadlines.shutdownNow();
    }
}
