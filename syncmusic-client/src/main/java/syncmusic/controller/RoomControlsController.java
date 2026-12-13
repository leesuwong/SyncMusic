package syncmusic.controller;

import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.value.ChangeListener;
import javafx.fxml.*;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;

import syncmusic.Message;
import syncmusic.RoomInfo;
import syncmusic.model.Song;
import syncmusic.ui.AnimationPolicy;
import syncmusic.ui.LpArtwork;
import syncmusic.ui.LpView;
import syncmusic.ui.Motion;

import java.io.IOException;
import java.util.function.*;

/** Shared controls live exclusively on the room page; the common player is personal-only. */
public final class RoomControlsController extends HBox {
    @FXML private Button previous, play, next, shuffle, repeat;
    @FXML private Slider seek;
    @FXML private Label title, artist, elapsed, total, playbackStatus;
    @FXML private Button favorite;
    @FXML private StackPane artSlot;
    private final Label permission = new Label();
    private final MenuButton settings = new MenuButton();
    private final LpView lp;
    private final HomeArtwork artwork;
    private final LpArtwork record;
    private Song song;
    private ReadOnlyObjectProperty<Image> currentArt;
    private final ChangeListener<Image> artChanged = (o, a, b) -> updateArt(b);
    private boolean dragging, ended;
    private final Consumer<String> command;
    private final LongConsumer seekAction;

    public RoomControlsController(
            Consumer<String> command,
            LongConsumer seekAction,
            Function<String, javafx.scene.Node> icons,
            Consumer<Song> favoriteAction,
            AnimationPolicy motion,
            HomeArtwork artwork) {
        this.command = command;
        this.seekAction = seekAction;
        this.artwork = artwork;
        record = new LpArtwork(208, motion);
        lp = record.lp();
        lp.setId("sharedLp");
        FXMLLoader loader =
                new FXMLLoader(getClass().getResource("/syncmusic/view/room-controls.fxml"));
        loader.setRoot(this);
        loader.setController(this);
        try {
            loader.load();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        decorate(previous, "previous", "이전 곡", icons);
        decorate(play, "play", "방 음악 재생 / 일시정지", icons);
        decorate(next, "next", "다음 곡", icons);
        decorate(shuffle, "shuffle", "랜덤 재생", icons);
        decorate(repeat, "repeat", "반복 없음", icons);
        decorate(favorite, "heart", "공유 곡 좋아요", icons);
        favorite.setOnAction(e -> favoriteAction.accept(song));
        play.getStyleClass().add("shared-play");
        settings.setId("roomSettingsButton");
        settings.getStyleClass().add("icon-button");
        permission.setId("roomPermission");
        permission.getStyleClass().add("muted");
        settings.setGraphic(icons.apply("more"));
        settings.setTooltip(new Tooltip("방 설정"));
        settings.setAccessibleText("방 설정");
        previous.setOnAction(e -> command.accept("PREVIOUS"));
        next.setOnAction(e -> command.accept("NEXT"));
        play.setOnAction(e -> command.accept("TOGGLE"));
        shuffle.setOnAction(e -> command.accept("SHUFFLE"));
        repeat.setOnAction(e -> command.accept("REPEAT"));
        seek.setOnMousePressed(e -> dragging = true);
        seek.setOnMouseReleased(e -> {
            dragging = false;
            seekAction.accept((long) seek.getValue());
        });
        seek.setOnKeyReleased(e -> seekAction.accept((long) seek.getValue()));
        artSlot.getChildren().add(record);
        widthProperty().addListener((o, a, b) -> sizeArtwork());
        updateArt(null);
    }

    private void decorate(
            Button b, String icon, String text, Function<String, javafx.scene.Node> icons) {
        b.setGraphic(icons.apply(icon));
        b.setTooltip(new Tooltip(text));
        b.setAccessibleText(text);
        b.getStyleClass().add("icon-button");
        Motion.button(b);
    }

    public void update(
            RoomInfo room,
            Message state,
            boolean host,
            boolean controls,
            Function<String, javafx.scene.Node> icons) {
        boolean track = state != null && state.track() != null;
        play.setDisable(!controls || !track || state.preparing());
        previous.setDisable(!controls || !track);
        next.setDisable(!controls || !track);
        shuffle.setDisable(!host);
        repeat.setDisable(!host);
        settings.setDisable(!host);
        seek.setDisable(!controls || !track || state.preparing());
        play.setGraphic(icons.apply(state != null && state.playing() ? "pause" : "play"));
        permission.setText(
                room == null
                        ? "음악방을 선택하세요"
                        : "방장 "
                                + java.util.Objects.toString(room.ownerName(), "없음")
                                + (host ? " (나)" : "")
                                + " · "
                                + (room.everyoneControls() ? "모두 재생 제어" : "방장만 재생 제어"));
        shuffle.pseudoClassStateChanged(
                javafx.css.PseudoClass.getPseudoClass("active"), room != null && room.shuffle());
        repeat.setGraphic(
                icons.apply(
                        room != null && "ONE".equals(room.repeatMode()) ? "repeat-one" : "repeat"));
        repeat.pseudoClassStateChanged(
                javafx.css.PseudoClass.getPseudoClass("active"),
                room != null && !"OFF".equals(room.repeatMode()));
        repeat.getTooltip()
                .setText(
                        room == null
                                ? "반복 없음"
                                : switch (room.repeatMode()) {
                                    case "ALL" -> "전체 반복";
                                    case "ONE" -> "한 곡 반복";
                                    default -> "반복 없음";
                                });
    }

    public void progress(long position, long duration) {
        if (!dragging) {
            seek.setMax(Math.max(1, duration));
            seek.setValue(position);
        }
        elapsed.setText(format(position));
        total.setText(format(duration));
    }

    private syncmusic.ui.FavoriteState favorites;

    public void favorites(syncmusic.ui.FavoriteState state) {
        favorites = state;
        state.bind(favorite, () -> song);
    }

    public void track(Song next, Message state, boolean connected) {
        boolean finished =
                state != null
                        && !state.playing()
                        && !state.preparing()
                        && state.duration() > 0
                        && state.position() >= state.duration();
        boolean endChanged = ended != finished;
        ended = finished;
        if (!java.util.Objects.equals(song, next)) {
            if (currentArt != null) currentArt.removeListener(artChanged);
            song = next;
            currentArt = next == null ? null : artwork.image(next);
            if (next != null) {
                currentArt.addListener(artChanged);
            }
            updateArt(currentArt == null ? null : currentArt.get());
            sizeArtwork();
        }
        if (endChanged) updateArt(currentArt == null ? null : currentArt.get());
        title.setText(next == null ? "함께 들을 곡을 골라보세요" : next.title());
        artist.setText(
                next == null
                        ? "공유 재생목록에 음악을 추가하세요"
                        : next.artist() == null || next.artist().isBlank()
                                ? "아티스트 정보 없음"
                                : next.artist());
        if (favorites != null) favorites.refresh();
        else favorite.setDisable(next == null || !connected);
        playbackStatus.setText(
                !connected
                        ? "공유 플레이어 · 연결 대기"
                        : state != null && state.preparing()
                                ? "공유 플레이어 · 음악 준비 중"
                                : state != null && state.playing()
                                        ? "공유 플레이어 · 함께 듣는 중"
                                        : "공유 플레이어 · 일시정지");
    }

    public void playing(boolean value) {
        record.setPlaying(value);
    }

    public LpView lp() {
        return lp;
    }

    public Label permission() {
        return permission;
    }

    public void dispose() {
        if (currentArt != null) currentArt.removeListener(artChanged);
        record.dispose();
    }

    private void updateArt(Image image) {
        record.show(
                song == null || ended ? null : song.fileHash(), image, artwork.fallbackCover(song));
    }

    private void sizeArtwork() {
        double size = getWidth() < 650 ? 160 : 208;
        artSlot.setMinSize(size + 48, size + 4);
        artSlot.setPrefSize(size + 48, size + 4);
        artSlot.setMaxSize(size + 48, size + 4);
        record.setMaxSize(size + 48, size);
        record.setPrefSize(size + 48, size);
    }

    private static String format(long ms) {
        long s = Math.max(0, ms) / 1000;
        return String.format("%d:%02d", s / 60, s % 60);
    }

    public MenuButton settings() {
        return settings;
    }
}
