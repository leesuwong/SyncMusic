package syncmusic;

import static org.junit.jupiter.api.Assertions.*;

import static syncmusic.DesktopSmokeTest.*;

import javafx.scene.control.*;
import javafx.stage.Stage;

import syncmusic.model.*;
import syncmusic.ui.*;

import java.nio.file.*;
import java.util.*;

final class SettingsViewChecks {
    static void verify(SyncMusicApp[] apps, Stage[] stages, TestDatabase db, Path dir)
            throws Exception {
        var app = apps[0];
        var stage = stages[0];
        var settings = fx(() -> (AppearanceSettings) value(app, "appearance"));
        Song song = db.song(dir, 710, 30000);
        fx(() -> {
            var method =
                    SyncMusicApp.class.getDeclaredMethod("requestPersonal", Song.class, List.class);
            method.setAccessible(true);
            method.invoke(app, song, List.of(song));
            button(stage, "settingsPageButton").fire();
            return null;
        });
        waitFor(() -> playing(app));
        Object media = fx(() -> player(app)), client = fx(() -> value(app, "client"));
        Object room = fx(() -> value(app, "roomId"));
        fx(() -> {
            stage.setWidth(1440);
            stage.setHeight(1000);
            return null;
        });
        waitFor(() -> stage.getScene().getWidth() > 1438);
        for (var theme : GlassTheme.values())
            fx(() -> {
                ((ToggleButton) stage.getScene().lookup("#themeCard" + theme.name())).fire();
                assertEquals(theme, settings.theme);
                assertSame(media, player(app));
                assertSame(client, value(app, "client"));
                assertEquals(room, value(app, "roomId"));
                capture(stage, "settings-v5-" + theme.name().toLowerCase(Locale.ROOT) + ".png");
                return null;
            });
        fx(() -> {
            ((ToggleButton) stage.getScene().lookup("#themeCardMIDNIGHT")).fire();
            Label heading=(Label)stage.getScene().lookup("#preferencesPage .page-title");
            stage.getScene().getRoot().applyCss();double fontBefore=heading.getFont().getSize();
            ((ComboBox<String>) stage.getScene().lookup("#textSizeSelector")).setValue("크게");
            stage.getScene().getRoot().applyCss();assertTrue(heading.getFont().getSize()>fontBefore);
            var art=new javafx.scene.image.WritableImage(16,16);for(int y=0;y<16;y++)for(int x=0;x<16;x++)art.getPixelWriter().setColor(x,y,javafx.scene.paint.Color.RED);
            ((syncmusic.controller.HomeArtwork)value(app,"artwork")).remember(song,art);
            ((CheckBox) stage.getScene().lookup("#animationsEnabled")).setSelected(false);
            assertFalse(((ThemeManager) value(app, "themes")).motion.enabledProperty().get());
            ((CheckBox) stage.getScene().lookup("#coverBackgroundEnabled")).setSelected(true);
            assertTrue(settings.coverBackground);
            var background=(GlassBackground)value(app,"glassBackground");
            var tint=(javafx.scene.paint.Color)((javafx.scene.shape.Ellipse)background.getChildren().get(0)).getFill();
            assertTrue(tint.getSaturation()<=.381);assertTrue(tint.getBrightness()<=.33);
            assertTrue(playing(app));
            capture(stage, "settings-v5-large.png");
            ((CheckBox) stage.getScene().lookup("#coverBackgroundEnabled")).setSelected(false);
            button(stage, "resetDesignButton").fire();
            stage.getScene().getRoot().applyCss();
            stage.getScene().getRoot().layout();
            assertEquals("보통", settings.textSize);
            assertFalse(settings.coverBackground);
            ((ToggleButton) stage.getScene().lookup("#settingsCategory2")).fire();
            ((CheckBox) stage.getScene().lookup("#roomMembership")).setSelected(false);
            assertFalse(((CheckBox) stage.getScene().lookup("#notifyMembership")).isSelected());
            ((CheckBox) stage.getScene().lookup("#roomInvitations")).setSelected(false);
            assertFalse(((CheckBox) stage.getScene().lookup("#notifyInvitations")).isSelected());
            ((CheckBox) stage.getScene().lookup("#doNotDisturb")).setSelected(true);
            assertFalse(settings.notify("chat"));
            var receiver=SyncMusicApp.class.getDeclaredMethod("receive",Message.class);receiver.setAccessible(true);receiver.invoke(app,Message.notice("ERROR",null,"필수 보안 경고 테스트"));
            assertEquals("필수 보안 경고 테스트",((Label)value(app,"status")).getText());
            for (int i = 1; i < 6; i++) {
                ((ToggleButton) stage.getScene().lookup("#settingsCategory" + i)).fire();
                for (int j = 0; j < 6; j++)
                    assertEquals(
                            i == j, stage.getScene().lookup("#settingsDetail" + j).isVisible());
                capture(stage, "settings-v5-category" + i + ".png");
            }
            button(stage, "resetSettingsButton").fire();
            stage.getScene().getRoot().applyCss();
            stage.getScene().getRoot().layout();
            assertTrue(settings.membership);
            assertFalse(settings.doNotDisturb);
            assertSame(media, player(app));
            assertTrue(playing(app));
            ((ToggleButton) stage.getScene().lookup("#settingsCategory1")).fire();
            ((CheckBox) stage.getScene().lookup("#rememberSong")).setSelected(true);
            ((CheckBox) stage.getScene().lookup("#rememberPosition")).setSelected(true);
            ((CheckBox) stage.getScene().lookup("#autoNext")).setSelected(false);
            ((javafx.scene.control.Slider) stage.getScene().lookup("#volumeSlider")).setValue(.32);
            ((ToggleButton) stage.getScene().lookup("#settingsCategory0")).fire();
            stage.setWidth(1140);
            stage.setHeight(800);
            return null;
        });
        waitFor(() -> stage.getScene().getWidth() < 1142);
        fx(() -> {
            capture(stage, "settings-v5-compact.png");
            return null;
        });
        long count = db.scalar("SELECT COUNT(*) FROM play_history");
        Path profile = fx(() -> ((Path) value(settings, "baseFile")).getParent());
        String port = fx(() -> field(stage, "portField").getText());
        long savedPosition = fx(() -> (Long) value(app, "personalPosition"));
        fx(() -> {
            apps[0].stop();
            stages[0].close();
            System.setProperty("syncmusic.data", profile.toString());
            System.setProperty("syncmusic.cache", dir.resolve("restored-cache").toString());
            apps[0] = new SyncMusicApp();
            stages[0] = new Stage();
            apps[0].start(stages[0]);
            field(stages[0], "portField").setText(port);
            field(stages[0], "usernameField").setText("desktop_0");
            field(stages[0], "passwordField").setText("TestPassword9!");
            button(stages[0], "connectButton").fire();
            return null;
        });
        waitFor(() -> value(apps[0], "account") != null && value(apps[0], "personalSong") != null);
        fx(() -> {
            assertEquals(song.id(), ((Song) value(apps[0], "personalSong")).id());
            assertNull(value(apps[0], "personalToken"));
            assertFalse(playing(apps[0]));
            assertTrue((Long) value(apps[0], "personalPosition") >= savedPosition);
            assertEquals(
                    .32, ((Slider) stages[0].getScene().lookup("#volumeSlider")).getValue(), .001);
            assertFalse(((AppearanceSettings) value(apps[0], "appearance")).autoNext);
            button(stages[0], "settingsPageButton").fire();
            return null;
        });
        assertEquals(count, db.scalar("SELECT COUNT(*) FROM play_history"));
    }
}
