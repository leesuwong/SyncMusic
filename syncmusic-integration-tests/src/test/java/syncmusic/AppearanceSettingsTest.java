package syncmusic;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import syncmusic.ui.*;

import java.nio.file.*;

class AppearanceSettingsTest {
    @TempDir Path dir;

    @Test
    void appearanceRoundTripDoesNotTouchLibraryOrCredentials() throws Exception {
        Path library = dir.resolve("library.json");
        Files.writeString(library, "preserve existing library");
        Path path = dir.resolve("appearance.properties");
        var settings = new AppearanceSettings(path);
        settings.load();
        assertEquals(GlassTheme.MIDNIGHT, settings.theme);
        for (var theme : GlassTheme.values()) {
            settings.theme = theme;
            settings.animations = false;
            settings.save();
            var restored = new AppearanceSettings(path);
            restored.load();
            assertEquals(theme, restored.theme);
            assertFalse(restored.animations);
        }
        assertEquals("preserve existing library", Files.readString(library));
        Files.writeString(path, "theme=unknown\nanimations=true\n");
        settings.load();
        assertEquals(GlassTheme.MIDNIGHT, settings.theme);
        assertTrue(settings.animations);
    }

    @Test
    void palettesKeepRequestedColoursAndReadableForegrounds() {
        assertEquals(6, GlassTheme.values().length);
        assertEquals("#10182B", GlassTheme.MIDNIGHT.base);
        assertEquals("#EBEDF4", GlassTheme.PEARL.blue);
        for (var theme : GlassTheme.values()) {
            // Verify foreground contrast against each palette colour composited with fixed glass.
            var ink = javafx.scene.paint.Color.web(theme.dark ? "#F4F7FF" : "#17283F");
            var glass = javafx.scene.paint.Color.web(theme.dark ? "#1B2D46" : "#F9FBFF");
            for (var hex : new String[] {theme.base, theme.blue, theme.teal, theme.violet}) {
                var bg = javafx.scene.paint.Color.web(hex).interpolate(glass, theme.panelOpacity);
                double a = luminance(ink), b = luminance(bg);
                assertTrue(
                        (Math.max(a, b) + .05) / (Math.min(a, b) + .05) >= 4.5, theme + " " + hex);
                var background = javafx.scene.paint.Color.web(hex);
                if (!theme.dark)
                    background = background.interpolate(javafx.scene.paint.Color.WHITE, .32);
                var muted = javafx.scene.paint.Color.web(theme.dark ? "#B9CBE4" : "#20344F");
                a = luminance(muted);
                b = luminance(background);
                assertTrue(
                        (Math.max(a, b) + .05) / (Math.min(a, b) + .05) >= 4.5,
                        "Body text " + theme + " " + hex);
            }
        }
    }

    @Test
    void userProfilesPersistResetAndKeepLibraries() throws Exception {
        var settings = new AppearanceSettings(dir.resolve("appearance.properties"));
        settings.profile("server:userA");
        settings.theme = GlassTheme.OCEAN;
        settings.textSize = "크게";
        settings.coverBackground = true;
        settings.rememberSong = true;
        settings.rememberPosition = true;
        settings.lastPosition = 4500;
        settings.defaultVolume = .25;
        settings.lastVolume = .42;
        settings.autoNext = false;
        settings.repeat = "ONE";
        settings.shuffle = true;
        settings.doNotDisturb = true;
        settings.chatSound = true;
        settings.lastSong =
                new syncmusic.model.Song(9, "Test", "Artist", "song.wav", "a".repeat(64), 10000);
        settings.save();
        var restored = new AppearanceSettings(dir.resolve("appearance.properties"));
        restored.profile("server:userA");
        assertEquals(GlassTheme.OCEAN, restored.theme);
        assertEquals("크게", restored.textSize);
        assertEquals(4500, restored.lastPosition);
        assertEquals(9, restored.lastSong.id());
        assertFalse(restored.autoNext);
        assertEquals(.42, restored.lastVolume);
        assertFalse(restored.notify("chat"));
        assertFalse(restored.audible("invite"));
        restored.profile("server:userB");
        assertEquals(GlassTheme.MIDNIGHT, restored.theme);
        assertNull(restored.lastSong);
        assertTrue(restored.autoNext);
        assertFalse(restored.coverBackground);
        restored.profile("server:userA");
        restored.resetDesign();
        assertEquals(GlassTheme.MIDNIGHT, restored.theme);
        assertFalse(restored.autoNext);
        assertEquals(9, restored.lastSong.id());
        Files.writeString(dir.resolve("library.json"), "unchanged");
        restored.reset();
        restored.save();
        restored.profile("server:userA");
        assertNull(restored.lastSong);
        assertEquals(0, restored.lastPosition);
        assertEquals(.7, restored.defaultVolume);
        assertTrue(restored.autoNext);
        assertEquals("unchanged", Files.readString(dir.resolve("library.json")));
    }

    private static double linear(double c) {
        return c <= .04045 ? c / 12.92 : Math.pow((c + .055) / 1.055, 2.4);
    }

    private static double luminance(javafx.scene.paint.Color c) {
        return .2126 * linear(c.getRed())
                + .7152 * linear(c.getGreen())
                + .0722 * linear(c.getBlue());
    }
}
