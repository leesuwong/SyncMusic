package syncmusic.ui;

import javafx.animation.*;
import javafx.beans.InvalidationListener;
import javafx.beans.Observable;
import javafx.beans.property.*;
import javafx.scene.*;
import javafx.scene.effect.DropShadow;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.scene.paint.*;
import javafx.scene.shape.*;
import javafx.scene.text.*;
import javafx.stage.Stage;
import javafx.util.Duration;

import syncmusic.model.Song;

import java.util.*;

/** Vinyl graphics only. Surface light stays still while grooves and label rotate. */
public final class LpView extends StackPane {
    private final Group disc = new Group();
    private final Circle label, oldLabel, reflection;
    private final Group brand;
    private final RotateTransition rotation;
    private final TranslateTransition floating;
    private final FadeTransition labelFade;
    private final Timeline colorFade = new Timeline();
    private final ObjectProperty<Color> tint = new SimpleObjectProperty<>();
    private final ReadOnlyBooleanWrapper motionAvailable = new ReadOnlyBooleanWrapper();
    private final AnimationPolicy policy;
    private final List<Observable> watched = new ArrayList<>();
    private final InvalidationListener visibility = o -> update();
    private final InvalidationListener windowChanged = o -> watch();
    private boolean playing, disposed, floats;
    private Image image;
    private GlassTheme theme = GlassTheme.MIDNIGHT;
    private static final Map<Image, Color> COLORS = new WeakHashMap<>();

    public LpView(double size, AnimationPolicy policy) {
        this.policy = policy;
        getStyleClass().add("syncmusic-lp");
        setMinSize(size, size);
        setPrefSize(size, size);
        setMaxSize(size, size);
        setAccessibleText("SyncMusic LP 음반");
        double c = size / 2;
        Circle vinyl =
                new Circle(
                        c,
                        c,
                        c - 2,
                        new RadialGradient(
                                0,
                                0,
                                .32,
                                .24,
                                .85,
                                true,
                                CycleMethod.NO_CYCLE,
                                new Stop(0, Color.web("#202328")),
                                new Stop(.45, Color.web("#111317")),
                                new Stop(1, Color.web("#08090C"))));
        vinyl.setStroke(Color.web("#373B42"));
        vinyl.setStrokeWidth(.8);
        disc.getChildren().add(vinyl);
        ImageView surface = new ImageView(Material.GROOVES);
        surface.setFitWidth(size);
        surface.setFitHeight(size);
        surface.setSmooth(true);
        disc.getChildren().add(surface);
        // Subtle uneven groove wear gives the rotating vinyl a visible reference;
        // the incident-light layer remains stationary, like a real light source.
        for (int i = 0; i < 5; i++) {
            double radius = size * (.325 + i * .017);
            Arc grain = new Arc(c, c, radius, radius, 24 + i * 7, 38 - i * 3);
            grain.setType(ArcType.OPEN);
            grain.setFill(Color.TRANSPARENT);
            grain.setStroke(Color.web("#B5BAC9", .13 - i * .015));
            grain.setStrokeWidth(Math.max(.5, size * .0012));
            grain.setMouseTransparent(true);
            disc.getChildren().add(grain);
        }
        label = new Circle(c, c, size * .175, defaultLabelPaint());
        label.setStroke(Color.web("#9A9DAF", .55));
        label.setStrokeWidth(size * .002);
        oldLabel = new Circle(c, c, size * .175);
        oldLabel.setOpacity(0);
        Circle logo = new Circle(c, c - size * .112, size * .025, Color.TRANSPARENT);
        logo.setStroke(
                new LinearGradient(
                        0,
                        0,
                        1,
                        1,
                        true,
                        CycleMethod.NO_CYCLE,
                        new Stop(0, Color.web("#A8D5ED")),
                        new Stop(.5, Color.web("#9992C8")),
                        new Stop(1, Color.web("#BBC6E8"))));
        logo.setStrokeWidth(Math.max(.8, size * .003));
        Circle logoCore = new Circle(c, c - size * .112, size * .017, Color.TRANSPARENT);
        Text name = new Text("SyncMusic");
        name.setFont(Font.font("Pretendard", FontWeight.SEMI_BOLD, size * .039));
        name.setFill(Color.web("#F1F4F8"));
        name.setX(c - name.getLayoutBounds().getWidth() / 2);
        name.setY(c - size * .039);
        brand = new Group(logo, logoCore, name);
        Circle hole = new Circle(c, c, size * .018, Color.web("#090B10"));
        disc.getChildren().addAll(label, oldLabel, brand, hole);
        reflection = new Circle(c - 2);
        reflection.setCenterX(c);
        reflection.setCenterY(c);
        reflection.setMouseTransparent(true);
        tint.addListener((o, a, b) ->
                reflection.setFill(
                        new LinearGradient(
                                0,
                                0,
                                1,
                                .8,
                                true,
                                CycleMethod.NO_CYCLE,
                                new Stop(0, Color.TRANSPARENT),
                                new Stop(.14, Color.TRANSPARENT),
                                new Stop(
                                        .27,
                                        Color.color(b.getRed(), b.getGreen(), b.getBlue(), .19)),
                                new Stop(.38, Color.color(.76, .83, .88, .075)),
                                new Stop(.48, Color.TRANSPARENT),
                                new Stop(.65, Color.TRANSPARENT),
                                new Stop(.79, Color.color(.51, .40, .65, .15)),
                                new Stop(.94, Color.TRANSPARENT))));
        tint.set(fallbackTint());
        setEffect(new DropShadow(size * .023, 0, size * .012, Color.color(0, 0, 0, .25)));
        ImageView incidentLight = new ImageView(Material.LIGHT);
        incidentLight.setFitWidth(size);
        incidentLight.setFitHeight(size);
        incidentLight.setMouseTransparent(true);
        Group reflectedLight = new Group(incidentLight, reflection);
        reflectedLight.setOpacity(.26);
        reflectedLight.setMouseTransparent(true);
        getChildren().addAll(disc, reflectedLight);
        rotation = new RotateTransition(Duration.seconds(8), disc);
        rotation.setByAngle(360);
        rotation.setCycleCount(Animation.INDEFINITE);
        rotation.setInterpolator(Interpolator.LINEAR);
        floating = new TranslateTransition(Duration.seconds(2.5), this);
        floating.setFromY(0);
        floating.setToY(-3);
        floating.setAutoReverse(true);
        floating.setCycleCount(Animation.INDEFINITE);
        floating.setInterpolator(Interpolator.EASE_BOTH);
        labelFade = new FadeTransition(Duration.millis(250), oldLabel);
        labelFade.setToValue(0);
        parentProperty().addListener((o, a, b) -> watch());
        sceneProperty()
                .addListener((o, a, b) -> {
                    if (a != null) a.windowProperty().removeListener(windowChanged);
                    if (b != null) b.windowProperty().addListener(windowChanged);
                    watch();
                });
        policy.enabledProperty().addListener(visibility);
    }

    private static final class Material {
        private static final Image GROOVES =
                new Image(
                        LpView.class
                                .getResource("/syncmusic/art/vinyl-grooves.png")
                                .toExternalForm());
        private static final Image LIGHT =
                new Image(
                        LpView.class
                                .getResource("/syncmusic/art/vinyl-light.png")
                                .toExternalForm());
    }

    private Paint defaultLabelPaint() {
        return new RadialGradient(
                0,
                0,
                .30,
                .20,
                .9,
                true,
                CycleMethod.NO_CYCLE,
                new Stop(0, Color.web(theme.violet).interpolate(Color.web("#343540"), .70)),
                new Stop(1, Color.web("#14151C")));
    }

    private Color fallbackTint() {
        return Color.web(theme.teal).deriveColor(0, .65, 1.25, 1);
    }

    public void setTheme(GlassTheme value) {
        if (theme == value) return;
        theme = value;
        if (image == null) {
            label.setFill(defaultLabelPaint());
            transitionColor(fallbackTint());
        }
    }

    private void watch() {
        if (disposed) return;
        watched.forEach(o -> o.removeListener(visibility));
        watched.clear();
        for (Node n = this; n != null; n = n.getParent()) {
            watched.add(n.visibleProperty());
            if (n.getProperties().get(GlassTheme.class) instanceof GlassTheme t) setTheme(t);
        }
        if (getScene() != null) {
            var w = getScene().getWindow();
            if (w != null) {
                watched.add(w.showingProperty());
                if (w instanceof Stage s) watched.add(s.iconifiedProperty());
            }
        }
        watched.forEach(o -> o.addListener(visibility));
        update();
    }

    private void update() {
        if (disposed) return;
        boolean minimized =
                getScene() != null && getScene().getWindow() instanceof Stage s && s.isIconified();
        boolean active =
                policy.enabledProperty().get() && AnimationPolicy.shown(this) && !minimized;
        motionAvailable.set(active);
        if (playing && active) rotation.play();
        else rotation.pause();
        if (floats && active) floating.play();
        else {
            floating.pause();
            if (!policy.enabledProperty().get()) setTranslateY(0);
        }
        if (!active) {
            labelFade.stop();
            oldLabel.setOpacity(0);
            colorFade.stop();
            tint.set(image == null ? fallbackTint() : accent(image));
        }
    }

    public ReadOnlyBooleanProperty motionAvailableProperty() {
        return motionAvailable.getReadOnlyProperty();
    }

    public void setFloating(boolean value) {
        floats = value;
        update();
    }

    public void setPlaying(boolean value) {
        if (playing != value) {
            playing = value;
            update();
        }
    }

    public void show(Song song) {
        if (song == null) setCoverImage(null);
    }

    public void setCoverImage(Image next) {
        if (next != null && (next.isError() || next.getPixelReader() == null)) next = null;
        if (image == next) return;
        labelFade.stop();
        oldLabel.setFill(label.getFill());
        image = next;
        label.setFill(next == null ? defaultLabelPaint() : new ImagePattern(next));
        brand.setVisible(next == null);
        if (motionAvailable.get()) {
            oldLabel.setOpacity(1);
            labelFade.playFromStart();
        } else oldLabel.setOpacity(0);
        transitionColor(next == null ? fallbackTint() : accent(next));
    }

    private void transitionColor(Color target) {
        colorFade.stop();
        if (!motionAvailable.get()) {
            tint.set(target);
            return;
        }
        colorFade
                .getKeyFrames()
                .setAll(
                        new KeyFrame(
                                Duration.millis(300),
                                new KeyValue(tint, target, Interpolator.EASE_BOTH)));
        colorFade.playFromStart();
    }

    /** At most 256 samples once per image, shared weak cache; no full image scans per frame. */
    public static Color accent(Image image) {
        Color cached = COLORS.get(image);
        if (cached != null) return cached;
        var reader = image.getPixelReader();
        if (reader == null) return Color.web("#587D83");
        double r = 0, g = 0, b = 0, w = 0;
        for (int y = 0; y < 16; y++)
            for (int x = 0; x < 16; x++) {
                Color c =
                        reader.getColor(
                                Math.min(
                                        (int) image.getWidth() - 1,
                                        (int) ((x + .5) * image.getWidth() / 16)),
                                Math.min(
                                        (int) image.getHeight() - 1,
                                        (int) ((y + .5) * image.getHeight() / 16)));
                double a = c.getOpacity();
                r += c.getRed() * a;
                g += c.getGreen() * a;
                b += c.getBlue() * a;
                w += a;
            }
        Color raw = w == 0 ? Color.web("#587D83") : Color.color(r / w, g / w, b / w);
        Color result =
                Color.hsb(
                        raw.getHue(),
                        Math.min(.48, raw.getSaturation()),
                        Math.max(.35, Math.min(.65, raw.getBrightness())));
        COLORS.put(image, result);
        return result;
    }

    public Animation.Status rotationStatus() {
        return rotation.getStatus();
    }

    public double angle() {
        return disc.getRotate();
    }

    public void dispose() {
        disposed = true;
        rotation.stop();
        floating.stop();
        labelFade.stop();
        colorFade.stop();
        watched.forEach(o -> o.removeListener(visibility));
        watched.clear();
        policy.enabledProperty().removeListener(visibility);
        if (getScene() != null) getScene().windowProperty().removeListener(windowChanged);
    }
}
