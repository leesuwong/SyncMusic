package syncmusic.ui;

import javafx.scene.image.Image;
import javafx.scene.layout.Pane;

/** A centered vinyl record; artwork is shown only inside its circular label. */
public final class LpArtwork extends Pane {
    private final LpView lp;
    private final double base;
    private String track, requestedTrack;
    private Image requestedImage, fallback;
    private boolean playing;

    public LpArtwork(double diameter, AnimationPolicy motion) {
        base = diameter;
        lp = new LpView(diameter, motion);
        lp.setManaged(false);
        getChildren().add(lp);
        setMinSize(0, 0);
        // Preserve the existing graphic slot, with the record centered inside it.
        setPrefSize(diameter * 1.25, diameter);
        setMaxSize(diameter * 1.25, diameter);
    }

    public LpView lp() {
        return lp;
    }

    public boolean hasCover() {
        return track != null;
    }

    public void show(String key, Image image, Image fallback) {
        requestedTrack = key;
        requestedImage = image;
        this.fallback = fallback;
        if (key == null || track != null || playing) present();
    }

    public void setPlaying(boolean value) {
        playing = value;
        if (value && requestedTrack != null) present();
        lp.setPlaying(value && requestedTrack != null);
    }

    private void present() {
        track = requestedTrack;
        lp.setCoverImage(track == null ? null : requestedImage == null ? fallback : requestedImage);
        if (track == null) lp.setPlaying(false);
    }

    @Override
    protected void layoutChildren() {
        double d = Math.max(0, Math.min(getWidth(), getHeight()));
        lp.resize(base, base);
        lp.setScaleX(d / base);
        lp.setScaleY(d / base);
        lp.relocate((getWidth() - base) / 2, (getHeight() - base) / 2);
    }

    public void dispose() {
        lp.dispose();
        requestedImage = fallback = null;
    }
}
