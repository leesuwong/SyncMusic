package syncmusic.transfer;

import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.function.LongConsumer;

public final class AudioFiles {
    public static final long MAX_BYTES =
            Long.parseLong(System.getenv().getOrDefault("SYNCMUSIC_MAX_FILE_MB", "20"))
                    * 1024
                    * 1024;

    private AudioFiles() {}

    public static String extension(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot).toLowerCase(Locale.ROOT);
    }

    public static String verify(Path path, String name) throws IOException {
        byte[] head = new byte[16];
        try (InputStream in = Files.newInputStream(path)) {
            if (in.read(head) < 12) throw new IOException("음악 파일이 너무 짧습니다.");
        }
        String ext = extension(name);
        boolean riff =
                head[0] == 'R'
                        && head[1] == 'I'
                        && head[2] == 'F'
                        && head[3] == 'F'
                        && head[8] == 'W'
                        && head[9] == 'A'
                        && head[10] == 'V'
                        && head[11] == 'E';
        boolean id3 = head[0] == 'I' && head[1] == 'D' && head[2] == '3';
        boolean frame = (head[0] & 255) == 255 && (head[1] & 224) == 224;
        boolean mp4 = head[4] == 'f' && head[5] == 't' && head[6] == 'y' && head[7] == 'p';
        return switch (ext) {
            case ".wav" -> {
                if (!riff) throw new IOException("WAV 헤더가 올바르지 않습니다.");
                yield "audio/wav";
            }
            case ".mp3" -> {
                if (!id3 && !frame) throw new IOException("MP3 헤더가 올바르지 않습니다.");
                yield "audio/mpeg";
            }
            case ".m4a" -> {
                if (!mp4) throw new IOException("M4A 헤더가 올바르지 않습니다.");
                yield "audio/mp4";
            }
            case ".aac" -> {
                if (!frame) throw new IOException("AAC 헤더가 올바르지 않습니다.");
                yield "audio/aac";
            }
            default -> throw new IOException("MP3, PCM WAV, M4A, AAC 파일만 등록할 수 있습니다.");
        };
    }

    public static String copy(InputStream in, OutputStream out, long size, LongConsumer progress)
            throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[65536];
            long done = 0;
            while (done < size) {
                if (Thread.currentThread().isInterrupted())
                    throw new InterruptedIOException("파일 전송이 취소됐습니다.");
                int n = in.read(buffer, 0, (int) Math.min(buffer.length, size - done));
                if (n < 0) throw new EOFException("파일 전송이 중단됐습니다.");
                out.write(buffer, 0, n);
                digest.update(buffer, 0, n);
                done += n;
                progress.accept(done);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static void validSize(long size) throws IOException {
        if (size < 12 || size > MAX_BYTES || MAX_BYTES < 1 || MAX_BYTES > 64L * 1024 * 1024)
            throw new IOException("파일 크기 제한: " + MAX_BYTES / 1024 / 1024 + " MB");
    }
}
