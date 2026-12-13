package syncmusic;

import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.HexFormat;

public record LocalTrack(Path path, String hash) {
    public static LocalTrack read(Path path) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream in = Files.newInputStream(path)) {
                byte[] buffer = new byte[65536];
                int count;
                while ((count = in.read(buffer)) != -1) digest.update(buffer, 0, count);
            }
            return new LocalTrack(path.toAbsolutePath(), HexFormat.of().formatHex(digest.digest()));
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }

    @Override
    public String toString() {
        return path.getFileName().toString();
    }
}
