package syncmusic.ui;

import javafx.scene.effect.GaussianBlur;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.*;

/** Static blurred background only: foreground text is never blurred. */
public final class GlassBackground extends Pane {
    private final Ellipse blue = new Ellipse(), teal = new Ellipse(), violet = new Ellipse();
    private final GaussianBlur blur = new GaussianBlur();
    private final Rectangle lightVeil = new Rectangle();

    public GlassBackground() {
        setMouseTransparent(true);
        getChildren().addAll(blue, teal, violet, lightVeil);
        lightVeil.setFill(Color.WHITE);
        lightVeil.widthProperty().bind(widthProperty());
        lightVeil.heightProperty().bind(heightProperty());
        for (var e : new Ellipse[] {blue, teal, violet}) {
            e.setEffect(blur);
            e.setOpacity(.67);
        }
        var clip = new Rectangle();
        clip.widthProperty().bind(widthProperty());
        clip.heightProperty().bind(heightProperty());
        clip.setArcWidth(32);
        clip.setArcHeight(32);
        setClip(clip);
        theme(GlassTheme.MIDNIGHT);
    }

    public void theme(GlassTheme theme) {
        setBackground(
                new Background(
                        new BackgroundFill(Color.web(theme.base), new CornerRadii(16), null)));
        blue.setFill(Color.web(theme.blue));
        teal.setFill(Color.web(theme.teal));
        violet.setFill(Color.web(theme.violet));
        blur.setRadius(theme.blur);
        lightVeil.setOpacity(theme.dark ? 0 : .32);
    }

    public void cover(javafx.scene.image.Image image, GlassTheme theme) {
        theme(theme);
        if (image == null || image.getPixelReader() == null) return;
        double r = 0, g = 0, b = 0, n = 0;
        var pixels = image.getPixelReader();
        for (int y = 0; y < 8; y++)
            for (int x = 0; x < 8; x++) {
                var c =
                        pixels.getColor(
                                (int) ((image.getWidth() - 1) * x / 7),
                                (int) ((image.getHeight() - 1) * y / 7));
                if (c.getOpacity() < .5) continue;
                r += c.getRed();
                g += c.getGreen();
                b += c.getBlue();
                n++;
            }
        if (n == 0) return;
        var average = Color.color(r / n, g / n, b / n);
        double saturation = Math.min(.38, Math.max(.12, average.getSaturation()));
        double brightness = theme.dark ? .32 : .78;
        blue.setFill(Color.hsb(average.getHue(), saturation, brightness));
        teal.setFill(Color.hsb((average.getHue() + 24) % 360, saturation * .8, brightness * .9));
        violet.setFill(Color.hsb((average.getHue() + 330) % 360, saturation, brightness));
    }

    @Override
    protected void layoutChildren() {
        double w = getWidth(), h = getHeight();
        place(blue, w * .66, h * .02, w * .42, h * .43);
        place(teal, w * .12, h * .72, w * .43, h * .60);
        place(violet, w * .92, h * .87, w * .53, h * .60);
    }

    private void place(Ellipse e, double x, double y, double rx, double ry) {
        e.setCenterX(x);
        e.setCenterY(y);
        e.setRadiusX(rx);
        e.setRadiusY(ry);
    }
}
