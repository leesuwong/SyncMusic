package syncmusic;

import static org.junit.jupiter.api.Assertions.*;

import static syncmusic.DesktopSmokeTest.*;

import javafx.animation.Animation;
import javafx.scene.Scene;
import javafx.scene.image.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.stage.Stage;

import syncmusic.ui.*;

/** Deterministic visual state tests, with no network or media engine replacements. */
final class LpViewChecks {
    static void verify() throws Exception {
        Stage stage = fx(Stage::new);
        AnimationPolicy policy = new AnimationPolicy();
        LpArtwork art = fx(() -> new LpArtwork(208, policy));
        WritableImage blue = fx(() -> image(Color.DODGERBLUE)), red = fx(() -> image(Color.RED));
        try {
            fx(() -> {
                StackPane root = new StackPane(art);
                policy.attach(root);
                stage.setScene(new Scene(root, 420, 310));
                stage.show();
                root.applyCss();
                root.layout();
                assertFalse(art.hasCover());
                assertTrue(((javafx.scene.Node) value(art.lp(), "brand")).isVisible());
                var fitted = syncmusic.controller.HomeArtwork.square(blue);
                assertEquals(0, fitted.getPixelReader().getColor(0, 0).getOpacity(), .001);
                assertEquals(Color.DODGERBLUE, fitted.getPixelReader().getColor(0, 16));
                assertEquals(Color.DODGERBLUE, fitted.getPixelReader().getColor(31, 16));
                art.show("blue", blue, blue);
                assertFalse(
                        art.hasCover(), "Selecting a track before playback keeps the default LP");
                art.setPlaying(true);
                return null;
            });
            fx(() -> {
                geometry(art);
                assertTrue(art.hasCover());
                assertEquals(
                        8000,
                        ((javafx.animation.RotateTransition) value(art.lp(), "rotation"))
                                .getDuration()
                                .toMillis());
                return null;
            });
            double angle = fx(() -> art.lp().angle());
            waitFor(() -> Math.abs(art.lp().angle() - angle) > 1);
            double paused =
                    fx(() -> {
                        art.setPlaying(false);
                        return art.lp().angle();
                    });
            Thread.sleep(100);
            fx(() -> {
                assertEquals(paused, art.lp().angle(), .001);
                assertTrue(art.hasCover());
                geometry(art);
                art.setPlaying(true);
                assertEquals(paused, art.lp().angle(), .01, "Resume must not rewind rotation");
                art.show("red", red, blue);
                geometry(art);
                assertSame(red, value(art.lp(), "image"));
                Color tint = LpView.accent(red);
                assertTrue(tint.getSaturation() <= .481);
                assertTrue(tint.getBrightness() <= .651);
                assertSame(tint, LpView.accent(red), "Palette is cached");
                art.setVisible(false);
                assertNotEquals(Animation.Status.RUNNING, art.lp().rotationStatus());
                art.setVisible(true);
                return null;
            });
            waitFor(() -> art.lp().rotationStatus() == Animation.Status.RUNNING);
            fx(() -> {
                for (int i = 0; i < 30; i++) {
                    art.show("fast-" + i, i % 2 == 0 ? blue : red, blue);
                    art.setPlaying(i % 2 == 0);
                }
                art.show("final", blue, blue);
                art.setPlaying(true);
                policy.enabledProperty().set(false);
                assertNotEquals(Animation.Status.RUNNING, art.lp().rotationStatus());
                geometry(art);
                assertSame(blue, value(art.lp(), "image"));
                for (double width : new double[] {260, 208, 130}) {
                    art.setMaxSize(width, width / 1.25);
                    art.setPrefSize(width, width / 1.25);
                    stage.getScene().getRoot().layout();
                    geometry(art);
                }
                art.show(null, null, blue);
                art.setPlaying(false);
                stage.getScene().getRoot().layout();
                assertFalse(art.hasCover());
                geometry(art);
                assertEquals(1, art.getChildren().size());
                assertTrue(((javafx.scene.Node) value(art.lp(), "brand")).isVisible());
                assertEquals(
                        art.getWidth() / 2, art.lp().getLayoutX() + art.lp().getWidth() / 2, .01);
                for (GlassTheme theme : GlassTheme.values()) art.lp().setTheme(theme);
                return null;
            });
        } finally {
            fx(() -> {
                art.dispose();
                stage.close();
                return null;
            });
        }
    }

    private static WritableImage image(Color color) {
        WritableImage result = new WritableImage(48, 32);
        for (int y = 0; y < 32; y++)
            for (int x = 0; x < 48; x++) result.getPixelWriter().setColor(x, y, color);
        return result;
    }

    private static void geometry(LpArtwork art) {
        art.layout();
        assertEquals(1, art.getChildren().size(), "Only a circular LP, no outer album sleeve");
        double d = Math.min(art.getWidth(), art.getHeight());
        assertEquals(d, art.lp().getWidth() * art.lp().getScaleX(), .01);
        assertEquals(art.getWidth() / 2, art.lp().getLayoutX() + art.lp().getWidth() / 2, .01);
        assertEquals(art.getHeight() / 2, art.lp().getLayoutY() + art.lp().getHeight() / 2, .01);
    }
}
