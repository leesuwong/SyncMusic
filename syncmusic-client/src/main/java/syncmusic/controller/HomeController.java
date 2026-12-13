package syncmusic.controller;

import javafx.animation.PauseTransition;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.value.ChangeListener;
import javafx.fxml.*;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.layout.*;
import javafx.scene.shape.SVGPath;
import javafx.util.Duration;

import syncmusic.model.*;
import syncmusic.ui.*;

import java.io.IOException;
import java.util.*;
import java.util.function.Consumer;

/** Home presentation only. Recent history and chart counts always come from the TCP server. */
public final class HomeController extends VBox {
    @FXML private Label greeting, connection, recentHeading, chartStatus;
    @FXML private HBox recent, hero, recentHeader, chartTabs;
    @FXML private ScrollPane recentScroll;
    @FXML private GridPane today;
    @FXML private Button together, recentAll;
    @FXML private VBox discovery;
    @FXML private StackPane lpSlot;
    private final LpView lp;
    private final LpArtwork record;
    private final HomeArtwork artwork;
    private final Consumer<Song> play, favorite;
    private final Consumer<ChartPeriod> requestChart;
    private final ToggleGroup periods = new ToggleGroup();
    private final PauseTransition chartTimeout = new PauseTransition(Duration.seconds(8));
    private ChartPeriod period = ChartPeriod.DAY;
    private List<Song> history = List.of();
    private List<RankingItem> ranking = List.of();
    private String personalHash;
    private Song personalCoverSong;
    private Image mediaImage;
    private ReadOnlyObjectProperty<Image> currentArt;
    private final ChangeListener<Image> artChanged = (o, a, b) -> updateLabel(b);
    private boolean singleColumn;

    public HomeController(
            Consumer<Song> play,
            Consumer<ChartPeriod> requestChart,
            Runnable recentAction,
            Runnable togetherAction,
            Consumer<Song> favorite,
            AnimationPolicy motion,
            HomeArtwork artwork) {
        this.play = play;
        this.requestChart = requestChart;
        this.favorite = favorite;
        this.artwork = artwork;
        var loader = new FXMLLoader(getClass().getResource("/syncmusic/view/home.fxml"));
        loader.setRoot(this);
        loader.setController(this);
        try {
            loader.load();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        together.setOnAction(e -> togetherAction.run());
        recentAll.setOnAction(e -> recentAction.run());
        Motion.button(together);
        Motion.button(recentAll);
        record = new LpArtwork(224, motion);
        record.setMaxSize(224, 224);
        record.setPrefSize(224, 224);
        lp = record.lp();
        lp.setId("homeLp");
        lpSlot.getChildren().add(record);
        updateLabel(null);
        for (var value : ChartPeriod.values()) {
            ToggleButton tab =
                    new ToggleButton(
                            switch (value) {
                                case DAY -> "일간";
                                case WEEK -> "주간";
                                case ALL -> "전체";
                            });
            tab.setId("homeChart" + value.name());
            tab.setToggleGroup(periods);
            tab.setUserData(value);
            tab.getStyleClass().add("home-period");
            tab.setSelected(value == period);
            tab.setOnAction(e -> {
                tab.setSelected(true);
                period = value;
                refreshChart();
            });
            chartTabs.getChildren().add(tab);
            Motion.button(tab);
        }
        chartTimeout.setOnFinished(e -> chartStatus.setText("차트를 불러오지 못했습니다. 기간을 다시 선택해 주세요."));
        recentScroll.viewportBoundsProperty().addListener((o, a, b) -> resizeCards());
        today.widthProperty()
                .addListener((o, a, b) -> {
                    boolean compact = b.doubleValue() < 800;
                    if (compact != singleColumn) {
                        singleColumn = compact;
                        renderChart();
                    }
                });
        account(null, "");
        renderHistory();
        renderChart();
    }

    public LpView lp() {
        return lp;
    }

    public ChartPeriod period() {
        return period;
    }

    public void account(String nickname, String status) {
        connection.setText(nickname == null ? "로그인하면 나의 최근 음악을 볼 수 있어요." : nickname + "님, 반가워요");
        chartTabs.setDisable(nickname == null);
    }

    public void recentOnly(boolean value) {
        greeting.setText(value ? "최근 들은 음악" : "홈");
        for (Node node : List.of(hero, discovery, recentHeader)) {
            node.setVisible(!value);
            node.setManaged(!value);
        }
        connection.setVisible(!value);
        connection.setManaged(!value);
    }

    public void history(List<PlaylistItem> data) {
        LinkedHashMap<Long, Song> unique = new LinkedHashMap<>();
        if (data != null)
            for (var item : data)
                if (item.song() != null) unique.putIfAbsent(item.song().id(), item.song());
        var next = unique.values().stream().limit(6).toList();
        if (!next.equals(history)) {
            history = next;
            renderHistory();
        }
    }

    public void refreshChart() {
        chartTimeout.stop();
        ranking = List.of();
        renderChart();
        chartStatus.setText("차트를 불러오는 중…");
        chartTimeout.playFromStart();
        requestChart.accept(period);
    }

    public void rankings(ChartPeriod received, List<RankingItem> data) {
        if (received != period)
            return; // A slow response from an earlier tab must not replace this tab.
        chartTimeout.stop();
        var next =
                data == null
                        ? List.<RankingItem>of()
                        : data.stream().filter(r -> r.song() != null).limit(10).toList();
        chartStatus.setText(next.isEmpty() ? "아직 이 기간의 재생 기록이 없습니다." : "");
        if (!ranking.equals(next)) {
            ranking = List.copyOf(next);
            renderChart();
        }
    }

    public void reset() {
        history = List.of();
        ranking = List.of();
        chartTimeout.stop();
        renderHistory();
        renderChart();
        personalPlayback(null, null, false);
    }

    private syncmusic.ui.FavoriteState favorites;

    public void favorites(syncmusic.ui.FavoriteState state) {
        favorites = state;
        renderHistory();
    }

    private void renderHistory() {
        recent.getChildren().clear();
        for (Song song : history) {
            HomeAlbumCover cover = new HomeAlbumCover(song, 158, artwork);
            Label title = text(song.title(), "row-title"), artist = text(artist(song), "muted");
            VBox content = new VBox(7, cover, title, artist);
            if (favorites != null) {
                HBox line = new HBox(4, title, favorites.button(song));
                line.setAlignment(Pos.CENTER_LEFT);
                title.setMinWidth(0);
                HBox.setHgrow(title, Priority.ALWAYS);
                content.getChildren().set(1, line);
            }
            Button card = new Button();
            card.setGraphic(content);
            card.setUserData(song);
            card.setId("recentSong" + song.id());
            card.getStyleClass().add("home-track");
            card.setTooltip(new Tooltip(song.title() + " · " + artist(song)));
            card.setAccessibleText(song.title() + " 개인 재생");
            card.setOnAction(e -> play.accept(song));
            card.setContextMenu(favoriteMenu(song));
            Motion.button(card);
            recent.getChildren().add(card);
        }
        if (history.isEmpty())
            recent.getChildren().add(text("개인 재생으로 들은 음악이 여기에 모입니다.", "home-empty"));
        recentAll.setDisable(history.isEmpty());
        resizeCards();
    }

    private void resizeCards() {
        double width =
                Math.max(
                        136, Math.min(180, (recentScroll.getViewportBounds().getWidth() - 96) / 6));
        recentScroll.setMinHeight(width + 82);
        recentScroll.setPrefHeight(width + 86);
        for (Node node : recent.getChildren())
            if (node instanceof Button button) {
                button.setMinWidth(width);
                button.setPrefWidth(width);
                button.setMaxWidth(width);
                VBox box = (VBox) button.getGraphic();
                ((HomeAlbumCover) box.getChildren().get(0)).setSize(width);
                box.getChildren().stream()
                        .filter(n -> n instanceof Label)
                        .forEach(n -> ((Label) n).setMaxWidth(width));
            }
    }

    private void renderChart() {
        today.getChildren().clear();
        today.getColumnConstraints().clear();
        int columns = singleColumn ? 1 : 2;
        for (int i = 0; i < columns; i++) {
            ColumnConstraints c = new ColumnConstraints();
            c.setPercentWidth(100.0 / columns);
            c.setHgrow(Priority.ALWAYS);
            today.getColumnConstraints().add(c);
        }
        int half = (ranking.size() + 1) / 2;
        for (int i = 0; i < ranking.size(); i++) {
            RankingItem item = ranking.get(i);
            Song song = item.song();
            Label rank = text(String.format("%02d", item.rank()), "home-rank");
            rank.setMinWidth(30);
            HomeAlbumCover cover = new HomeAlbumCover(song, 42, artwork);
            VBox info = new VBox(4, text(song.title(), "row-title"), text(artist(song), "muted"));
            info.setMinWidth(0);
            HBox.setHgrow(info, Priority.ALWAYS);
            for (Node n : info.getChildren()) ((Label) n).setMaxWidth(Double.MAX_VALUE);
            Label count = text(item.playCount() + "회", "muted");
            count.setMinWidth(Region.USE_PREF_SIZE);
            Button playButton = new Button();
            playButton.setGraphic(playIcon());
            playButton.setId("homePlay" + item.songId());
            playButton.getStyleClass().add("icon-button");
            playButton.setTooltip(new Tooltip(song.title() + " 개인 재생"));
            playButton.setAccessibleText(item.rank() + "위 " + song.title() + " 개인 재생");
            playButton.setOnAction(e -> play.accept(song));
            Motion.button(playButton);
            HBox row = new HBox(12, rank, cover, info, count, playButton);
            if (favorites != null) row.getChildren().add(favorites.button(song));
            row.setAlignment(Pos.CENTER_LEFT);
            row.setUserData(item);
            row.getStyleClass().add("home-ranking-row");
            row.setMinWidth(0);
            ContextMenu menu = favoriteMenu(song);
            row.setOnContextMenuRequested(e -> menu.show(row, e.getScreenX(), e.getScreenY()));
            today.add(
                    row,
                    singleColumn ? 0 : i / Math.max(1, half),
                    singleColumn ? i : i % Math.max(1, half));
        }
        if (ranking.isEmpty()) chartStatus.setText("아직 이 기간의 재생 기록이 없습니다.");
        chartStatus.visibleProperty().unbind();
        chartStatus.setVisible(ranking.isEmpty());
        chartStatus.setManaged(ranking.isEmpty());
    }

    private ContextMenu favoriteMenu(Song song) {
        MenuItem save = new MenuItem("좋아하는 곡에 저장");
        save.setOnAction(e -> favorite.accept(song));
        ContextMenu menu = new ContextMenu(save);
        menu.setOnShowing(e ->
                save.setText(favorites != null && favorites.selected(song) ? "좋아요 취소" : "좋아요 등록"));
        return menu;
    }

    private static Label text(String value, String style) {
        Label label = new Label(value);
        label.getStyleClass().add(style);
        label.setMinWidth(0);
        return label;
    }

    private static String artist(Song song) {
        return song.artist() == null || song.artist().isBlank() ? "아티스트 정보 없음" : song.artist();
    }

    private static Node playIcon() {
        SVGPath p = new SVGPath();
        p.setContent("M7 4L19 12L7 20Z");
        p.getStyleClass().add("ui-glyph");
        StackPane box = new StackPane(p);
        box.setMinSize(20, 24);
        box.setPrefSize(20, 24);
        return box;
    }

    public void personalPlayback(Song song, Image image, boolean playing) {
        String hash = song == null ? null : song.fileHash();
        if (!Objects.equals(hash, personalHash)) {
            if (currentArt != null) currentArt.removeListener(artChanged);
            personalHash = hash;
            personalCoverSong = song;
            mediaImage = null;
            currentArt = song == null ? null : artwork.image(song);
            if (currentArt != null) currentArt.addListener(artChanged);
            updateLabel(currentArt == null ? null : currentArt.get());
        }
        if (image != null && image != mediaImage) {
            mediaImage = image;
            artwork.remember(song, image);
        }
        record.setPlaying(song != null && playing);
    }

    private void updateLabel(Image image) {
        record.show(personalHash, image, artwork.fallbackCover(personalCoverSong));
    }

    public void dispose() {
        chartTimeout.stop();
        if (currentArt != null) currentArt.removeListener(artChanged);
        record.dispose();
        artwork.close();
    }
}
