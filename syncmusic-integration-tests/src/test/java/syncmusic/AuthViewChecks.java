package syncmusic;

import static org.junit.jupiter.api.Assertions.*;

import static syncmusic.DesktopSmokeTest.*;

import javafx.scene.control.*;
import javafx.stage.Stage;

import syncmusic.model.UserInfo;
import syncmusic.ui.*;

import java.nio.file.*;
import java.util.*;

final class AuthViewChecks {
    static void verify(SyncMusicApp[] apps, Stage[] stages) throws Exception {
        var app = apps[0];
        var stage = stages[0];
        fx(() -> {
            var logout = SyncMusicApp.class.getDeclaredMethod("disconnect");
            logout.setAccessible(true);
            logout.invoke(app);
            logout.invoke(apps[1]);
            stage.setWidth(1440);
            stage.setHeight(1000);
            button(stage, "authRetry").fire();
            return null;
        });
        waitFor(() ->
                ((Label) value(value(app, "authView"), "connection"))
                        .getText()
                        .contains("서버 연결 가능"));
        fx(() -> {
            ((ThemeManager) value(app, "themes")).motion.enabledProperty().set(true);
            return null;
        });
        double initialFloat = fx(() -> stage.getScene().lookup("#authLp").getTranslateY());
        double initialAngle = fx(() -> ((LpView) stage.getScene().lookup("#authLp")).angle());
        waitFor(() ->
                Math.abs(((LpView) stage.getScene().lookup("#authLp")).angle() - initialAngle) > 4);
        waitFor(() ->
                Math.abs(stage.getScene().lookup("#authLp").getTranslateY() - initialFloat) > .02);
        fx(() -> {
            assertNull(value(app, "account"));
            assertNull(value(app, "personalSong"));
            assertNull(value(app, "roomId"));
            assertTrue(
                    ((syncmusic.ui.FavoriteState) value(app, "favoriteState")).items().isEmpty());
            assertFalse(((javafx.scene.Node) value(app, "mainRoot")).isVisible());
            var themes = (ThemeManager) value(app, "themes");
            var lp = (LpView) stage.getScene().lookup("#authLp");
            themes.motion.enabledProperty().set(false);
            assertNotEquals(javafx.animation.Animation.Status.RUNNING, lp.rotationStatus());
            assertEquals(0, lp.getTranslateY(), .001);
            assertNotEquals(
                    javafx.animation.Animation.Status.RUNNING,
                    ((javafx.animation.TranslateTransition) value(lp, "floating")).getStatus());
            capture(stage, "auth-v6-login-ready.png");
            button(stage, "openReset").fire();
            assertTrue(button(stage, "finishVerification").isDisabled());
            assertTrue(button(stage, "verifyCode").isDisabled());
            capture(stage, "auth-v6-reset.png");
            button(stage, "authBack").fire();
            button(stage, "openSignup").fire();
            capture(stage, "auth-v6-signup.png");
            button(stage, "authBack").fire();
            themes.select(GlassTheme.PEARL);
            ((GlassBackground) value(app, "glassBackground")).theme(GlassTheme.PEARL);
            capture(stage, "auth-v6-pearl.png");
            themes.select(GlassTheme.MIDNIGHT);
            ((GlassBackground) value(app, "glassBackground")).theme(GlassTheme.MIDNIGHT);
            ((CheckBox) stage.getScene().lookup("#rememberUsername")).setSelected(true);
            field(stage, "usernameField").setText("desktop_1");
            field(stage, "passwordField").setText("TestPassword9!");
            field(stage, "passwordField").fireEvent(new javafx.event.ActionEvent());
            return null;
        });
        waitFor(() ->
                value(app, "account") != null
                        && ((UserInfo) value(app, "account")).username().equals("desktop_1")
                        && !((javafx.scene.Node) value(app, "authView")).isVisible());
        fx(() -> {
            assertNull(value(app, "personalSong"));
            assertNull(value(app, "roomId"));
            assertTrue(
                    ((syncmusic.ui.FavoriteState) value(app, "favoriteState")).items().isEmpty());
            assertTrue(((javafx.scene.Node) value(app, "mainRoot")).isVisible());
            Path file = (Path) value(value(app, "loginPreferences"), "file");
            Properties p = new Properties();
            try (var r = Files.newBufferedReader(file)) {
                p.load(r);
            }
            assertEquals(Set.of("username"), p.stringPropertyNames());
            assertEquals("desktop_1", p.getProperty("username"));
            return null;
        });
    }
}
