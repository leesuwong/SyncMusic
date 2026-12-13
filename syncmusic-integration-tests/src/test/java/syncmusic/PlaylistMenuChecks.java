package syncmusic;

import static org.junit.jupiter.api.Assertions.*;

import static syncmusic.DesktopSmokeTest.*;

import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.stage.Stage;

import syncmusic.ui.*;

final class PlaylistMenuChecks {
    static void verify(SyncMusicApp app, Stage stage) throws Exception {
        MenuButton more =
                fx(() -> {
                    stage.toFront();
                    stage.requestFocus();
                    var table = table(stage, "sharedPlaylist");
                    table.scrollTo(0);
                    table.applyCss();
                    table.layout();
                    return table.lookupAll(".menu-button").stream()
                            .filter(AnimationPolicy::shown)
                            .filter(n -> { var b = n.localToScene(n.getBoundsInLocal()); var t = table.localToScene(table.getBoundsInLocal()); return t.contains(b.getCenterX(), b.getCenterY()); })
                            .map(n -> (MenuButton) n)
                            .findFirst()
                            .orElseThrow();
                });
        Node original = fx(more::getParent);
        fx(() -> {
            javafx.event.Event.fireEvent(more, new javafx.scene.input.MouseEvent(
                    javafx.scene.input.MouseEvent.MOUSE_ENTERED, 10, 10, 10, 10,
                    javafx.scene.input.MouseButton.NONE, 0, false, false, false, false,
                    false, false, false, false, false, false, null));
            return null;
        });
        waitFor(more::isHover);
        fx(() -> {
            more.show();
            return null;
        });
        Thread.sleep(2300);
        fx(() -> {
            assertSame(original, more.getParent(), "Heartbeat must not replace the row controls");
            assertTrue(more.isShowing(), "Playlist menu must survive server STATE updates");
            assertTrue(more.isHover(), "Hover must remain on the same control");
            var popup = more.getItems().get(0).getParentPopup();
            assertTrue(popup.isAutoFix());
            assertTrue(popup.isAutoHide());
            assertTrue(popup.isHideOnEscape());
            ThemeManager themes = (ThemeManager) value(app, "themes");
            for (GlassTheme theme : GlassTheme.values()) {
                themes.select(theme);
                assertEquals(
                        theme, popup.getScene().getRoot().getProperties().get(GlassTheme.class));
                assertTrue(more.isShowing());
            }
            themes.select(GlassTheme.MIDNIGHT);
            capture(stage, "lp-menu-playlist.png");
            javafx.event.Event.fireEvent(popup.getScene().getRoot(), new javafx.scene.input.KeyEvent(
                    javafx.scene.input.KeyEvent.KEY_PRESSED, "", "", javafx.scene.input.KeyCode.ESCAPE,
                    false, false, false, false));
            return null;
        });
        waitFor(() -> !more.isShowing());
        MenuButton settings = fx(() -> (MenuButton) stage.getScene().lookup("#roomSettingsButton"));
        fx(() -> {
            settings.show();
            return null;
        });
        Thread.sleep(2200);
        fx(() -> {
            var rebuild = SyncMusicApp.class.getDeclaredMethod("rebuildRoomSettings");
            rebuild.setAccessible(true);
            var first = settings.getItems().get(0);
            rebuild.invoke(app);
            assertTrue(settings.isShowing());
            assertSame(first, settings.getItems().get(0));
            settings.hide();
            return null;
        });
        waitFor(() -> !settings.isShowing());
    }
}
