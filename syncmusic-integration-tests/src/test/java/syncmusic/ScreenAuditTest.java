package syncmusic;

import static org.junit.jupiter.api.Assertions.*;

import static syncmusic.DesktopSmokeTest.*;

import javafx.application.Platform;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.image.PixelFormat;
import javafx.stage.*;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import syncmusic.ui.*;

import java.awt.image.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

import javax.imageio.ImageIO;

/** Real application scenes, isolated database; separate JVM from DesktopSmokeTest. */
@EnabledIfSystemProperty(named = "syncmusic.audit", matches = "true")
class ScreenAuditTest {
    private final Path out =
            Path.of("target", "screen-audit", System.getProperty("glass.win.uiScale", "native"));
    private final List<String> evidence = new ArrayList<>();
    private SyncMusicApp auditing;

    @Test
    @Timeout(420)
    void allScreensThemesSizesAndFullscreen() throws Exception {
        Files.createDirectories(out);
        TestDatabase db = new TestDatabase();
        db.reset();
        var user = db.store.register("screen_audit", "AuditPassword9!", "화면 검증");
        var song = db.song(out, 1, 60000);
        db.store.addPersonal(
                user.id(), db.store.collections(user.id()).get(0).id(), List.of(song.id()));
        db.store.setFavorite(user.id(), song.id(), true);
        var room = db.store.rooms().create("화면 검증 음악방", user.id());
        db.store.rooms().add(room.id(), List.of(song), user.id());
        CountDownLatch started = new CountDownLatch(1);
        Platform.startup(started::countDown);
        assertTrue(started.await(8, TimeUnit.SECONDS));
        System.setProperty(
                "syncmusic.data",
                Files.createTempDirectory(out, "profile-").toAbsolutePath().toString());
        System.setProperty(
                "syncmusic.cache",
                Files.createTempDirectory(out, "cache-").toAbsolutePath().toString());
        SyncMusicApp app = fx(SyncMusicApp::new);
        auditing = app;
        Stage stage = fx(Stage::new);
        try (MusicServer server = new MusicServer("127.0.0.1", 0, db.store)) {
            fx(() -> {
                app.start(stage);
                ((ThemeManager) value(app, "themes")).motion.enabledProperty().set(false);
                return null;
            });
            for (int[] size : sizes()) {
                resize(stage, size);
                for (GlassTheme theme : themes()) {
                    theme(app, theme);
                    shot(stage, size, theme, "login");
                    fx(() -> {
                        button(stage, "openSignup").fire();
                        return null;
                    });
                    shot(stage, size, theme, "signup");
                    fx(() -> {
                        button(stage, "authBack").fire();
                        button(stage, "openReset").fire();
                        return null;
                    });
                    shot(stage, size, theme, "reset");
                    fx(() -> {
                        assertTrue(button(stage, "finishVerification").isDisabled());
                        button(stage, "authBack").fire();
                        return null;
                    });
                }
            }
            fx(() -> {
                field(stage, "portField").setText(Integer.toString(server.port()));
                field(stage, "usernameField").setText("screen_audit");
                field(stage, "passwordField").setText("AuditPassword9!");
                button(stage, "connectButton").fire();
                return null;
            });
            waitFor(() ->
                    value(app, "files") != null && !((Node) value(app, "authView")).isVisible());
            for (int[] size : sizes()) {
                resize(stage, size);
                for (GlassTheme theme : themes()) {
                    theme(app, theme);
                    for (String[] page :
                            new String[][] {
                                {"homePageButton", "home"},
                                {"onlinePageButton", "search"},
                                {"rankingPageButton", "charts"},
                                {"myPageButton", "mypage"},
                                {"favoritesNav", "favorites"},
                                {"recentPageButton", "recent"},
                                {"playlistsPageButton", "playlists"},
                                {"settingsPageButton", "settings"}
                            }) {
                        fx(() -> {
                            button(stage, page[0]).fire();
                            return null;
                        });
                        shot(stage, size, theme, page[1]);
                        fx(() -> {
                            inside(stage, stage.getScene().lookup("#playerBar"));
                            var side = (ScrollPane) stage.getScene().lookup("#sidebarScroll");
                            side.setVvalue(1);
                            stage.getScene().getRoot().layout();
                            inside(stage, button(stage, "settingsPageButton"));
                            side.setVvalue(0);
                            return null;
                        });
                    }
                    fx(() -> {
                        button(stage, "roomsPageButton").fire();
                        if (value(app, "roomId") != null) button(stage, "leaveRoomButton").fire();
                        return null;
                    });
                    waitFor(() -> value(app, "roomId") == null);
                    shot(stage, size, theme, "rooms");
                    waitFor(() ->
                            !((ListView<?>) stage.getScene().lookup("#roomList"))
                                    .getItems()
                                    .isEmpty());
                    fx(() -> {
                        ((ListView<?>) stage.getScene().lookup("#roomList"))
                                .getSelectionModel()
                                .selectFirst();
                        button(stage, "joinRoomButton").fire();
                        return null;
                    });
                    waitFor(() -> value(app, "roomId") != null);
                    shot(stage, size, theme, "together");
                    fx(() -> {
                        var body =
                                (javafx.scene.layout.VBox)
                                        ((ScrollPane) stage.getScene().lookup("#togetherScroll"))
                                                .getContent();
                        var heading = body.getChildren().get(0);
                        var inside = stage.getScene().lookup("#roomInside");
                        assertTrue(
                                inside.localToScene(inside.getBoundsInLocal()).getMinY()
                                        >= heading.localToScene(heading.getBoundsInLocal())
                                                .getMaxY(),
                                "Room details overlap heading");
                        return null;
                    });
                    fx(() -> {
                        ((ScrollPane) stage.getScene().lookup("#togetherScroll")).setVvalue(1);
                        stage.getScene().getRoot().layout();
                        inside(stage, stage.getScene().lookup("#chatEntry"));
                        return null;
                    });
                }
            }
            fx(() -> {
                stage.setFullScreen(true);
                return null;
            });
            waitFor(stage::isFullScreen);
            shot(
                    stage,
                    new int[] {
                        (int) fx(() -> stage.getScene().getWidth()).doubleValue(),
                        (int) fx(() -> stage.getScene().getHeight()).doubleValue()
                    },
                    GlassTheme.PEARL,
                    "fullscreen");
            fx(() -> {
                stage.setFullScreen(false);
                return null;
            });
            waitFor(() -> !stage.isFullScreen());
            evidence.add(
                    "OutputScale="
                            + fx(() -> stage.getOutputScaleX())
                            + "; glass.win.uiScale="
                            + System.getProperty("glass.win.uiScale", "unset"));
            Files.write(out.resolve("results.txt"), evidence);
        } finally {
            fx(() -> {
                app.stop();
                stage.close();
                return null;
            });
            db.store.close();
        }
    }

    private int[][] sizes() {
        return Boolean.getBoolean("syncmusic.audit.scaleOnly")
                ? new int[][] {{1280, 720}}
                : new int[][] {{1280, 720}, {1920, 1080}};
    }

    private GlassTheme[] themes() {
        return Boolean.getBoolean("syncmusic.audit.scaleOnly")
                ? new GlassTheme[] {GlassTheme.MIDNIGHT}
                : GlassTheme.values();
    }

    private void resize(Stage stage, int[] size) throws Exception {
        fx(() -> {
            stage.setWidth(size[0]);
            stage.setHeight(size[1]);
            return null;
        });
        fx(() -> {
            assertEquals(size[0], stage.getWidth(), 2, "Requested width");
            assertEquals(size[1], stage.getHeight(), 2, "Requested height");
            return null;
        });
    }

    private void theme(SyncMusicApp app, GlassTheme theme) throws Exception {
        fx(() -> {
            ((ThemeManager) value(app, "themes")).motion.enabledProperty().set(false);
            ((ThemeManager) value(app, "themes")).select(theme);
            ((GlassBackground) value(app, "glassBackground")).theme(theme);
            return null;
        });
    }

    private static void inside(Stage stage, Node node) {
        var b = node.localToScene(node.getBoundsInLocal());
        assertTrue(
                b.getMinX() >= -1
                        && b.getMinY() >= -1
                        && b.getMaxX() <= stage.getScene().getWidth() + 1
                        && b.getMaxY() <= stage.getScene().getHeight() + 1,
                node.getId() + " outside scene: " + b);
    }

    private void shot(Stage stage, int[] size, GlassTheme theme, String page) throws Exception {
        waitFor(() ->
                value(auditing, "pageMotion") == null
                        || ((javafx.animation.Animation) value(auditing, "pageMotion")).getStatus()
                                != javafx.animation.Animation.Status.RUNNING);
        BufferedImage image =
                fx(() -> {
                    stage.getScene().getRoot().applyCss();
                    stage.getScene().getRoot().layout();
                    for (Node node : stage.getScene().getRoot().lookupAll(".scroll-pane"))
                        if (node instanceof ScrollPane scroll && AnimationPolicy.shown(scroll))
                            scroll.setVvalue(0);
                    stage.getScene().getRoot().layout();
                    var source = stage.getScene().snapshot(null);
                    BufferedImage buffer =
                            new BufferedImage(
                                    (int) source.getWidth(),
                                    (int) source.getHeight(),
                                    BufferedImage.TYPE_INT_ARGB);
                    int[] pixels = ((DataBufferInt) buffer.getRaster().getDataBuffer()).getData();
                    source.getPixelReader()
                            .getPixels(
                                    0,
                                    0,
                                    buffer.getWidth(),
                                    buffer.getHeight(),
                                    PixelFormat.getIntArgbInstance(),
                                    pixels,
                                    0,
                                    buffer.getWidth());
                    return buffer;
                });
        String name = size[0] + "x" + size[1] + "-" + theme.name() + "-" + page;
        ImageIO.write(image, "png", out.resolve(name + ".png").toFile());
        evidence.add(name + " captured " + image.getWidth() + "x" + image.getHeight());
    }
}
