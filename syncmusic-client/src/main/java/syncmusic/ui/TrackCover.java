package syncmusic.ui;

import javafx.animation.*;
import javafx.geometry.Insets;
import javafx.scene.*;
import javafx.scene.layout.*;
import javafx.scene.paint.*;
import javafx.scene.shape.*;
import javafx.scene.text.*;
import javafx.util.Duration;

import syncmusic.model.Song;

/** 실제 앨범 이미지가 없는 곡에 사용하는, 곡 식별값 기반 벡터 커버. */
public final class TrackCover extends StackPane {
    private String identity;
    private Node current;
    private Animation transition;
    private final double size;

    public TrackCover(double size) {
        this.size = size;
        setMinSize(size, size);
        setPrefSize(size, size);
        setMaxSize(size, size);
        Rectangle clip = new Rectangle(size, size);
        clip.setArcWidth(size * .12);
        clip.setArcHeight(size * .12);
        setClip(clip);
        show(null);
    }

    public static Color accent(Song song) {
        String key = song == null ? "midnight" : song.fileHash();
        double[] hues = {18, 32, 163, 206, 253, 321};
        return Color.hsb(hues[Math.floorMod(key.hashCode(), hues.length)], .34, .68);
    }

    public void show(Song song) {
        String key = song == null ? "empty" : song.fileHash();
        if (key.equals(identity)) return;
        identity = key;
        if (transition != null) transition.stop();
        getChildren().clear();
        Node old = current;
        if (old != null) {
            old.setTranslateX(0);
            old.setOpacity(1);
            getChildren().add(old);
        }
        current = draw(song);
        getChildren().add(current);
        if (old == null) return;
        if (!AnimationPolicy.allowed(this)) {
            getChildren().remove(old);
            return;
        }
        current.setTranslateX(size * .65);
        current.setOpacity(0);
        transition =
                new Timeline(
                        new KeyFrame(
                                Duration.millis(380),
                                new KeyValue(current.translateXProperty(), 0, Motion.EASE),
                                new KeyValue(current.opacityProperty(), 1, Motion.EASE),
                                new KeyValue(old.translateXProperty(), -size * .5, Motion.EASE),
                                new KeyValue(old.opacityProperty(), 0, Motion.EASE)));
        transition.setOnFinished(e -> getChildren().remove(old));
        AnimationPolicy.play(this, transition);
    }

    private Node draw(Song song) {
        Color accent = accent(song);
        Pane cover = new Pane();
        cover.setBackground(
                new Background(
                        new BackgroundFill(
                                new LinearGradient(
                                        0,
                                        0,
                                        1,
                                        1,
                                        true,
                                        CycleMethod.NO_CYCLE,
                                        new Stop(0, accent),
                                        new Stop(1, Color.web("#211d2c"))),
                                CornerRadii.EMPTY,
                                Insets.EMPTY)));
        Circle glow = new Circle(size * .78, size * .22, size * .46, Color.color(1, 1, 1, .075));
        cover.getChildren().add(glow);
        for (int i = 0; i < 7; i++) {
            Circle ring = new Circle(size * .56, size * .53, size * (.18 + i * .031));
            ring.setFill(Color.TRANSPARENT);
            ring.setStroke(Color.color(1, 1, 1, .10));
            ring.setStrokeWidth(size / 250);
            cover.getChildren().add(ring);
        }
        Circle disc =
                new Circle(size * .56, size * .53, size * .16, Color.color(.05, .04, .07, .7));
        Circle label = new Circle(size * .56, size * .53, size * .07, accent.brighter());
        Circle hole = new Circle(size * .56, size * .53, size * .011, Color.web("#211d2c"));
        cover.getChildren().addAll(disc, label, hole);
        if (size > 100) {
            Text brand = new Text(size * .09, size * .14, "S Y N C M U S I C");
            brand.setFont(Font.font("Pretendard", size * .027));
            brand.setFill(Color.color(1, 1, 1, .75));
            Text caption =
                    new Text(
                            size * .09,
                            size * .90,
                            song != null && song.online() ? "A U D I U S" : "M I D N I G H T");
            caption.setFont(Font.font("Pretendard", size * .03));
            caption.setFill(Color.color(1, 1, 1, .8));
            cover.getChildren().addAll(brand, caption);
        }
        return cover;
    }

    public void stop() {
        if (transition != null) transition.stop();
    }
}
