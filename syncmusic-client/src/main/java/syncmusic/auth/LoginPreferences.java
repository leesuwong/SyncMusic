package syncmusic.auth;

import java.io.*;
import java.nio.file.*;
import java.util.Properties;

public final class LoginPreferences {
    private final Path file;
    public String username = "";

    public LoginPreferences(Path file) {
        this.file = file;
    }

    public void load() throws IOException {
        if (!Files.exists(file)) return;
        var p = new Properties();
        try (var in = Files.newBufferedReader(file)) {
            p.load(in);
        }
        String value = p.getProperty("username", "");
        username = value.matches("[A-Za-z0-9_.-]{3,32}") ? value : "";
    }

    public void save(String value) throws IOException {
        username = value;
        Files.createDirectories(file.toAbsolutePath().getParent());
        var p = new Properties();
        p.setProperty("username", value);
        Path tmp = Files.createTempFile(file.toAbsolutePath().getParent(), "login-", ".tmp");
        try {
            try (var out = Files.newBufferedWriter(tmp)) {
                p.store(out, "Username only; no password or token");
            }
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }
}
