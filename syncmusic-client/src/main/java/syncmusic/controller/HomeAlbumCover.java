package syncmusic.controller;

import javafx.scene.image.ImageView;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.Rectangle;

import syncmusic.model.Song;
import syncmusic.ui.TrackCover;

/** Square album artwork, with the existing vector cover until artwork is available. */
public final class HomeAlbumCover extends StackPane {
    public HomeAlbumCover(Song song, double size, HomeArtwork artwork) {
        TrackCover fallback = new TrackCover(142);
        fallback.show(song);
        fallback.scaleXProperty().bind(widthProperty().divide(142));
        fallback.scaleYProperty().bind(fallback.scaleXProperty());
        ImageView image = new ImageView();
        image.setPreserveRatio(true);
        image.imageProperty().bind(artwork.image(song));
        image.fitWidthProperty().bind(widthProperty());
        image.fitHeightProperty().bind(heightProperty());
        Rectangle clip = new Rectangle();
        clip.widthProperty().bind(widthProperty());
        clip.heightProperty().bind(heightProperty());
        clip.setArcWidth(14);
        clip.setArcHeight(14);
        setClip(clip);
        getChildren().addAll(fallback, image);
        setSize(size);
        setAccessibleText(song.title() + " 앨범 커버");
    }

    public void setSize(double size) {
        setMinSize(size, size);
        setPrefSize(size, size);
        setMaxSize(size, size);
    }
}
