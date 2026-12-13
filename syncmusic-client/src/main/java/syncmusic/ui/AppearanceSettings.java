package syncmusic.ui;

import java.io.*;
import java.nio.file.*;
import java.util.Properties;

/** UI preferences are separate from account/library files and never contain credentials. */
public final class AppearanceSettings {
    private Path file;
    private final Path baseFile;
    public GlassTheme theme = GlassTheme.MIDNIGHT;
    public boolean animations = true;
    public String textSize = "보통";
    public boolean coverBackground = false,
            rememberVolume = true,
            rememberSong = false,
            rememberPosition = false;
    public boolean autoNext = true,
            shuffle = false,
            chat = true,
            invitations = true,
            membership = true,
            sound = true,
            chatSound = false,
            doNotDisturb = false;
    public double defaultVolume = .7, lastVolume = .7;
    public String repeat = "OFF";
    public syncmusic.model.Song lastSong;
    public long lastPosition;

    public void profile(String identity) throws IOException {
        try {
            String key =
                    java.util.HexFormat.of()
                            .formatHex(
                                    java.security.MessageDigest.getInstance("SHA-256")
                                            .digest(
                                                    identity.getBytes(
                                                            java.nio.charset.StandardCharsets
                                                                    .UTF_8)));
            file = baseFile.resolveSibling("profiles").resolve(key + ".properties");
            reset();
            load();
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    public void rememberAuthenticationTheme() throws IOException {
        AppearanceSettings hint = new AppearanceSettings(baseFile);
        hint.theme = theme;
        hint.animations = animations;
        hint.save();
    }

    public void resetDesign() {
        theme = GlassTheme.MIDNIGHT;
        animations = true;
        textSize = "보통";
        coverBackground = false;
    }

    public void reset() {
        resetDesign();
        rememberVolume = true;
        rememberSong = false;
        rememberPosition = false;
        autoNext = true;
        shuffle = false;
        chat = true;
        invitations = true;
        membership = true;
        sound = true;
        chatSound = false;
        doNotDisturb = false;
        defaultVolume = .7;
        lastVolume = .7;
        repeat = "OFF";
        lastSong = null;
        lastPosition = 0;
    }

    public boolean notify(String kind) {
        return !doNotDisturb
                && switch (kind) {
                    case "chat" -> chat;
                    case "invite" -> invitations;
                    case "membership" -> membership;
                    default -> true;
                };
    }

    public boolean audible(String kind) {
        return notify(kind) && sound && (!kind.equals("chat") || chatSound);
    }

    private static double bounded(String value, double fallback) {
        try {
            double v = Double.parseDouble(value);
            return Double.isFinite(v) ? Math.max(0, Math.min(1, v)) : fallback;
        } catch (Exception e) {
            return fallback;
        }
    }

    public AppearanceSettings(Path file) {
        this.file = file;
        this.baseFile = file;
    }

    public void load() throws IOException {
        if (!Files.exists(file)) return;
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(file)) {
            p.load(r);
        }
        theme = GlassTheme.parse(p.getProperty("theme"));
        animations = Boolean.parseBoolean(p.getProperty("animations", "true"));
        for (var f : getClass().getFields()) {
            if (f.getType() == boolean.class && p.containsKey(f.getName()))
                try {
                    f.setBoolean(this, Boolean.parseBoolean(p.getProperty(f.getName())));
                } catch (IllegalAccessException e) {
                    throw new IOException(e);
                }
        }
        textSize = p.getProperty("textSize", "보통");
        if (!java.util.List.of("작게", "보통", "크게").contains(textSize)) textSize = "보통";
        repeat = p.getProperty("repeat", "OFF");
        if (!java.util.List.of("OFF", "ALL", "ONE").contains(repeat)) repeat = "OFF";
        defaultVolume = bounded(p.getProperty("defaultVolume"), .7);
        lastVolume = bounded(p.getProperty("lastVolume"), .7);
        try {
            lastPosition = Math.max(0, Long.parseLong(p.getProperty("lastPosition", "0")));
        } catch (NumberFormatException e) {
            lastPosition = 0;
        }
        lastSong = null;
        if (rememberSong && p.containsKey("lastSong"))
            try {
                lastSong =
                        new com.fasterxml.jackson.databind.ObjectMapper()
                                .readValue(p.getProperty("lastSong"), syncmusic.model.Song.class);
                lastSong.validate();
            } catch (Exception e) {
                lastSong = null;
                lastPosition = 0;
            }
        if (!rememberPosition) lastPosition = 0;
    }

    public void save() throws IOException {
        Path directory = file.toAbsolutePath().getParent();
        Files.createDirectories(directory);
        Path temp = Files.createTempFile(directory, "appearance-", ".tmp");
        try {
            Properties p = new Properties();
            p.setProperty("theme", theme.name());
            p.setProperty("animations", Boolean.toString(animations));
            for (var f : getClass().getFields())
                if (f.getType() == boolean.class)
                    try {
                        p.setProperty(f.getName(), Boolean.toString(f.getBoolean(this)));
                    } catch (IllegalAccessException e) {
                        throw new IOException(e);
                    }
            p.setProperty("textSize", textSize);
            p.setProperty("repeat", repeat);
            p.setProperty("defaultVolume", Double.toString(defaultVolume));
            p.setProperty("lastVolume", Double.toString(lastVolume));
            p.setProperty(
                    "lastPosition",
                    Long.toString(rememberSong && rememberPosition ? lastPosition : 0));
            if (rememberSong && lastSong != null)
                p.setProperty(
                        "lastSong",
                        new com.fasterxml.jackson.databind.ObjectMapper()
                                .writeValueAsString(lastSong));
            try (Writer w = Files.newBufferedWriter(temp)) {
                p.store(w, "SyncMusic appearance");
            }
            try {
                Files.move(
                        temp,
                        file,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
