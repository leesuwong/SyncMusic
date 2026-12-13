package syncmusic.transfer;

import com.fasterxml.jackson.databind.ObjectMapper;

import syncmusic.LocalTrack;
import syncmusic.model.Song;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.DoubleConsumer;

public final class FileTransferClient implements AutoCloseable {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final String host, token;
    private final int port;
    private final Path cache;
    private final Set<Socket> sockets = ConcurrentHashMap.newKeySet();
    private volatile boolean closed;
    private volatile String protectedHash = "";

    public FileTransferClient(String host, int port, String token, Path cache) throws IOException {
        this.host = host;
        this.port = port;
        this.token = token;
        this.cache = cache;
        Files.createDirectories(cache);
        clean();
    }

    public void protect(String hash) {
        protectedHash = hash == null ? "" : hash;
    }

    private Socket connect() throws IOException {
        if (closed) throw new IOException("파일 연결이 종료됐습니다.");
        Socket s = syncmusic.network.Transport.connect(host, port, 20000);
        try {
            sockets.add(s);
            if (closed) {
                s.close();
                throw new IOException("파일 연결이 종료됐습니다.");
            }
            return s;
        } catch (IOException e) {
            s.close();
            throw e;
        }
    }

    private void header(DataOutputStream out, String operation) throws IOException {
        out.writeUTF("SMF2");
        out.writeUTF(operation);
        out.writeUTF(token);
    }

    private void ok(DataInputStream in) throws IOException {
        if (!in.readUTF().equals("OK")) throw new IOException(in.readUTF());
    }

    public Song upload(Song song, Path file, DoubleConsumer progress) throws IOException {
        long size = Files.size(file);
        AudioFiles.validSize(size);
        AudioFiles.verify(file, song.fileName());
        Socket socket = connect();
        try (socket;
                DataOutputStream out =
                        new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
                DataInputStream in =
                        new DataInputStream(new BufferedInputStream(socket.getInputStream()));
                InputStream source = Files.newInputStream(file)) {
            header(out, "UPLOAD");
            out.writeUTF(JSON.writeValueAsString(song));
            out.writeLong(size);
            String hash =
                    AudioFiles.copy(source, out, size, n -> progress.accept((double) n / size));
            out.flush();
            if (!hash.equals(song.fileHash())) throw new IOException("등록 중 파일 내용이 변경됐습니다.");
            ok(in);
            return JSON.readValue(in.readUTF(), Song.class);
        } finally {
            sockets.remove(socket);
        }
    }

    public synchronized Path ensure(Song song, DoubleConsumer progress) throws IOException {
        if (!song.available()) throw new IOException("서버에 음악 파일이 없습니다. 같은 파일을 다시 등록하세요.");
        Path target = cache.resolve(song.fileHash() + AudioFiles.extension(song.fileName()));
        if (Files.isRegularFile(target)
                && Files.size(target) == song.fileSize()
                && LocalTrack.read(target).hash().equals(song.fileHash())) {
            Files.setLastModifiedTime(
                    target,
                    java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis()));
            progress.accept(1);
            return target;
        }
        Socket socket = connect();
        Path part = Files.createTempFile(cache, "download-", ".part");
        try (socket;
                DataOutputStream out = new DataOutputStream(socket.getOutputStream());
                DataInputStream in =
                        new DataInputStream(new BufferedInputStream(socket.getInputStream()))) {
            header(out, "DOWNLOAD");
            out.writeLong(song.id());
            out.flush();
            ok(in);
            Song received = JSON.readValue(in.readUTF(), Song.class);
            long size = in.readLong();
            AudioFiles.validSize(size);
            if (size != song.fileSize() || !received.fileHash().equals(song.fileHash()))
                throw new IOException("서버 음악 정보가 일치하지 않습니다.");
            String hash;
            try (OutputStream dest = Files.newOutputStream(part)) {
                hash = AudioFiles.copy(in, dest, size, n -> progress.accept((double) n / size));
            }
            if (!hash.equals(song.fileHash())) throw new IOException("다운로드 SHA-256 검증에 실패했습니다.");
            AudioFiles.verify(part, song.fileName());
            try {
                Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException busy) {
                // 같은 PC의 다른 창에서 먼저 받은 캐시를 재생 중일 수 있습니다.
                if (!Files.isRegularFile(target)
                        || Files.size(target) != size
                        || !LocalTrack.read(target).hash().equals(hash)) throw busy;
            }
            clean();
            return target;
        } finally {
            sockets.remove(socket);
            Files.deleteIfExists(part);
        }
    }

    public synchronized void clean() throws IOException {
        try (var parts = Files.list(cache)) {
            for (Path p :
                    parts.filter(Files::isRegularFile)
                            .filter(p -> p.getFileName().toString().endsWith(".part"))
                            .toList())
                if (Files.getLastModifiedTime(p).toMillis()
                        < System.currentTimeMillis() - 86_400_000) Files.deleteIfExists(p);
        }
        try (var paths = Files.list(cache)) {
            List<Path> files =
                    paths.filter(Files::isRegularFile)
                            .filter(p -> !p.getFileName().toString().endsWith(".part"))
                            .sorted(
                                    Comparator.comparingLong(p -> {
                                        try {
                                            return Files.getLastModifiedTime(p).toMillis();
                                        } catch (IOException e) {
                                            return 0;
                                        }
                                    }))
                            .toList();
            long total = 0;
            for (Path p : files) total += Files.size(p);
            for (Path p : files)
                if (total > 256L * 1024 * 1024
                        && !p.getFileName()
                                .toString()
                                .startsWith(protectedHash.isEmpty() ? "!" : protectedHash)) {
                    long size = Files.size(p);
                    Files.deleteIfExists(p);
                    total -= size;
                }
        }
    }

    public void close() {
        closed = true;
        for (Socket s : sockets)
            try {
                s.close();
            } catch (IOException ignored) {
            }
    }
}
