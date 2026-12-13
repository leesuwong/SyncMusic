package syncmusic;

/** Classpath launcher avoids the Java launcher special-case for Application subclasses. */
public final class ClientMain {
    public static void main(String[] args) {
        if (Boolean.getBoolean("syncmusic.portable")) {
            var data =
                    java.nio.file.Path.of(
                            System.getenv()
                                    .getOrDefault("LOCALAPPDATA", System.getProperty("user.home")),
                            "SyncMusic");
            System.setProperty(
                    "syncmusic.data",
                    System.getProperty("syncmusic.data", data.resolve("data").toString()));
            System.setProperty(
                    "syncmusic.cache",
                    System.getProperty("syncmusic.cache", data.resolve("cache").toString()));
            System.setProperty(
                    "javafx.cachedir",
                    System.getProperty("javafx.cachedir", data.resolve("javafx").toString()));
            // The jpackage launcher records its executable path; never depend on the shortcut's
            // cwd.
            String executable = System.getProperty("jpackage.app-path");
            if (executable != null
                    && System.getenv("SYNCMUSIC_TLS_CERTIFICATE") == null
                    && System.getenv("SYNCMUSIC_TLS_TRUSTSTORE") == null)
                System.setProperty(
                        "syncmusic.tls.certificate",
                        java.nio.file.Path.of(executable)
                                .getParent()
                                .resolve("server.cer")
                                .toString());
        }
        SyncMusicApp.main(args);
    }
}
