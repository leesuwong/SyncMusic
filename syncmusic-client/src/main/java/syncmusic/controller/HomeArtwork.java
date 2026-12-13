package syncmusic.controller;

import com.fasterxml.jackson.databind.*;

import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.beans.property.*;
import javafx.collections.MapChangeListener;
import javafx.scene.image.*;
import javafx.scene.media.Media;
import javafx.util.Duration;

import syncmusic.model.Song;
import syncmusic.transfer.AudioFiles;

import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Home-only, bounded artwork cache. No audio downloads or MediaPlayer are created. */
public final class HomeArtwork implements AutoCloseable {
    private Image defaultLabel;
    private final LinkedHashMap<String, Image> fallbackCovers = new LinkedHashMap<>(64, .75f, true);

    /** Reuse the existing library cover design; generated only once per track. FX thread only. */
    public Image fallbackCover(Song song) {
        if (song == null) return defaultLabel();
        Image cached = fallbackCovers.get(song.fileHash());
        if (cached != null) return cached;
        var cover = new syncmusic.ui.TrackCover(208);
        cover.show(song);
        cover.resize(208, 208);
        cover.layout();
        var parameters = new javafx.scene.SnapshotParameters();
        parameters.setFill(javafx.scene.paint.Color.TRANSPARENT);
        Image image = cover.snapshot(parameters, null);
        cover.stop();
        fallbackCovers.put(song.fileHash(), image);
        while (fallbackCovers.size() > 64)
            fallbackCovers.remove(fallbackCovers.keySet().iterator().next());
        return image;
    }

    private final Path audioCache;
    private final LinkedHashMap<String, ObjectProperty<Image>> images =
            new LinkedHashMap<>(64, .75f, true);
    private final ExecutorService worker =
            new ThreadPoolExecutor(
                    2,
                    2,
                    0,
                    TimeUnit.SECONDS,
                    new ArrayBlockingQueue<>(24),
                    r -> {
                        var t = new Thread(r, "home-artwork");
                        t.setDaemon(true);
                        return t;
                    });
    private final HttpClient http =
            HttpClient.newBuilder()
                    .connectTimeout(java.time.Duration.ofSeconds(4))
                    .followRedirects(HttpClient.Redirect.NEVER)
                    .build();
    private final Set<Runnable> metadataCleanup = new HashSet<>();
    private final ScheduledExecutorService deadlines =
            Executors.newSingleThreadScheduledExecutor(r -> {
                var t = new Thread(r, "home-artwork-deadline");
                t.setDaemon(true);
                return t;
            });
    private boolean closed;

    public HomeArtwork(Path audioCache) {
        this.audioCache = audioCache;
    }

    public Image defaultLabel() {
        if (defaultLabel == null) {
            var canvas = new javafx.scene.canvas.Canvas(128, 128);
            var g = canvas.getGraphicsContext2D();
            g.setFill(javafx.scene.paint.Color.web("#AACBFF"));
            g.fillRect(0, 0, 128, 128);
            g.setFill(javafx.scene.paint.Color.web("#142B49"));
            g.setFont(
                    javafx.scene.text.Font.font(
                            "Pretendard", javafx.scene.text.FontWeight.SEMI_BOLD, 16));
            g.setTextAlign(javafx.scene.text.TextAlignment.CENTER);
            g.fillText("SYNC", 64, 42);
            g.fillText("MUSIC", 64, 100);
            defaultLabel = canvas.snapshot(null, null);
        }
        return defaultLabel;
    }

    /** FX-thread access. Properties let already rendered cards receive late metadata. */
    public ReadOnlyObjectProperty<Image> image(Song song) {
        var existing = images.get(song.fileHash());
        if (existing != null) return existing;
        var value = new SimpleObjectProperty<Image>();
        images.put(song.fileHash(), value);
        while (images.size() > 64) images.remove(images.keySet().iterator().next());
        if (closed) return value;
        try {
            worker.execute(() -> {
                try {
                    if (song.online()) {
                        Image image = online(song.externalId());
                        Platform.runLater(() -> {
                            if (!closed
                                    && images.get(song.fileHash()) == value
                                    && value.get() == null) value.set(image);
                        });
                    } else {
                        Path file =
                                audioCache
                                        .resolve(
                                                song.fileHash()
                                                        + AudioFiles.extension(song.fileName()))
                                        .normalize();
                        if (file.startsWith(audioCache.normalize()) && Files.isRegularFile(file))
                            Platform.runLater(() -> metadata(song, file, value));
                    }
                } catch (Exception ignored) {
                    /* Artwork failure keeps the usable fallback and playback. */
                }
            });
        } catch (RejectedExecutionException ignored) {
        }
        return value;
    }

    public void remember(Song song, Image image) {
        if (song == null || image == null || image.isError()) return;
        image(song);
        var property = images.get(song.fileHash());
        if (property.get() != image) property.set(square(image));
    }

    private void metadata(Song song, Path path, ObjectProperty<Image> target) {
        if (closed || images.get(song.fileHash()) != target || target.get() != null) return;
        try {
            Media media = new Media(path.toUri().toString());
            PauseTransition timeout = new PauseTransition(Duration.seconds(3));
            @SuppressWarnings("unchecked")
            MapChangeListener<String, Object>[] listener = new MapChangeListener[1];
            Runnable[] cleanup = new Runnable[1];
            cleanup[0] =
                    () -> {
                        media.getMetadata().removeListener(listener[0]);
                        timeout.stop();
                        metadataCleanup.remove(cleanup[0]);
                    };
            listener[0] =
                    change -> {
                        if (change.wasAdded() && change.getValueAdded() instanceof Image image) {
                            if (!closed && images.get(song.fileHash()) == target)
                                target.set(square(image));
                            cleanup[0].run();
                        }
                    };
            media.getMetadata().addListener(listener[0]);
            metadataCleanup.add(cleanup[0]);
            timeout.setOnFinished(e -> cleanup[0].run());
            timeout.play();
            if (media.getMetadata().get("image") instanceof Image image) {
                target.set(square(image));
                cleanup[0].run();
            }
        } catch (RuntimeException ignored) {
        }
    }

    private Image online(String id) throws Exception {
        if (id == null || !id.matches("[A-Za-z0-9]{1,32}")) return null;
        JsonNode data =
                new ObjectMapper()
                        .readTree(
                                read(
                                        URI.create(
                                                "https://api.audius.co/v1/tracks/"
                                                        + id
                                                        + "?app_name=SyncMusic"),
                                        false))
                        .path("data");
        if (data.isArray()) data = data.path(0);
        JsonNode artwork = data.path("artwork");
        String url = artwork.path("480x480").asText(artwork.path("150x150").asText(""));
        if (url.isBlank()) return null;
        URI original = URI.create(url);
        List<URI> candidates = new ArrayList<>();
        candidates.add(original);
        for (JsonNode mirror : artwork.path("mirrors")) {
            URI base = URI.create(mirror.asText());
            candidates.add(
                    new URI(
                            "https",
                            null,
                            base.getHost(),
                            -1,
                            original.getPath(),
                            original.getQuery(),
                            null));
            if (candidates.size() == 3) break;
        }
        for (URI uri : candidates)
            try {
                Image image =
                        new Image(new ByteArrayInputStream(read(uri, true)), 256, 256, true, true);
                if (!image.isError()) return square(image);
            } catch (Exception ignored) {
            }
        return null;
    }

    private byte[] read(URI uri, boolean image) throws Exception {
        // HTTPS with default certificate validation, no redirects to a different/private target.
        if (!"https".equals(uri.getScheme())
                || uri.getHost() == null
                || uri.getUserInfo() != null
                || uri.getPort() != -1 && uri.getPort() != 443)
            throw new IOException("Invalid artwork URL");
        for (InetAddress a : InetAddress.getAllByName(uri.getHost()))
            if (a.isAnyLocalAddress()
                    || a.isLoopbackAddress()
                    || a.isLinkLocalAddress()
                    || a.isSiteLocalAddress()
                    || a.isMulticastAddress()) throw new IOException("Private artwork address");
        var response =
                http.send(
                        HttpRequest.newBuilder(uri)
                                .timeout(java.time.Duration.ofSeconds(6))
                                .GET()
                                .build(),
                        HttpResponse.BodyHandlers.ofInputStream());
        ScheduledFuture<?> deadline = null;
        try (InputStream in = response.body()) {
            deadline =
                    deadlines.schedule(
                            () -> {
                                try {
                                    in.close();
                                } catch (IOException ignored) {
                                }
                            },
                            6,
                            TimeUnit.SECONDS);
            if (response.statusCode() != 200
                    || image
                            && !response.headers()
                                    .firstValue("Content-Type")
                                    .orElse("")
                                    .startsWith("image/"))
                throw new IOException("Artwork unavailable");
            byte[] bytes = in.readNBytes(2 * 1024 * 1024 + 1);
            if (bytes.length > 2 * 1024 * 1024) throw new IOException("Artwork too large");
            return bytes;
        } finally {
            if (deadline != null) deadline.cancel(false);
        }
    }

    public static Image square(Image image) {
        if (image == null || image.isError() || image.getPixelReader() == null) return null;
        int iw = (int) image.getWidth(), ih = (int) image.getHeight();
        int side = Math.min(256, Math.min(iw, ih));
        if (side < 1) return null;
        if (iw == ih && iw <= 256) return image;
        // Preserve the entire cover. Bounded letterboxing replaces the old center crop.
        var result = new WritableImage(side, side);
        var reader = image.getPixelReader();
        var writer = result.getPixelWriter();
        double scale = (double) side / Math.max(iw, ih);
        int width = Math.max(1, (int) Math.round(iw * scale)),
                height = Math.max(1, (int) Math.round(ih * scale));
        int left = (side - width) / 2, top = (side - height) / 2;
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++)
                writer.setArgb(
                        left + x,
                        top + y,
                        reader.getArgb(
                                Math.min(iw - 1, (int) (x / scale)),
                                Math.min(ih - 1, (int) (y / scale))));
        return result;
    }

    @Override
    public void close() {
        closed = true;
        fallbackCovers.clear();
        worker.shutdownNow();
        deadlines.shutdownNow();
        new ArrayList<>(metadataCleanup).forEach(Runnable::run);
        images.clear();
    }
}
