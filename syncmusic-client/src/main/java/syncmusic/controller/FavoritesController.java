package syncmusic.controller;

import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.ListChangeListener;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.shape.SVGPath;

import syncmusic.model.*;
import syncmusic.ui.FavoriteState;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.*;

public final class FavoritesController extends VBox {
    private final TableView<FavoriteEntry> table = new TableView<>();
    private final TextField search = new TextField();
    private final FavoriteState state;
    private final BiConsumer<List<Song>, Boolean> play;
    private final Label count = new Label();
    private int sorting;

    public FavoritesController(
            FavoriteState state,
            HomeArtwork artwork,
            BiConsumer<List<Song>, Boolean> play,
            Consumer<Song> save,
            Consumer<Song> share,
            Runnable discover) {
        this.state = state;
        this.play = play;
        setId("favoritesPage");
        getStyleClass().addAll("page", "favorites-page");
        setSpacing(20);
        Label heading = label("좋아하는 곡", "page-title");
        SVGPath heart = new SVGPath();
        heart.setContent("M12 21C10 19 2 13 2 7C2 1 9 0 12 5C15 0 22 1 22 7C22 13 14 19 12 21Z");
        heart.getStyleClass().add("favorite-hero-heart");
        heart.setScaleX(3);
        heart.setScaleY(3);
        StackPane art = new StackPane(heart);
        art.getStyleClass().add("favorite-hero-art");
        art.setMinSize(144, 144);
        art.setPrefSize(144, 144);
        Button all = new Button("▶  전체 재생"), random = new Button("⤨  랜덤 재생");
        all.setId("favoritesPlayAll");
        random.setId("favoritesShuffle");
        all.getStyleClass().add("primary");
        all.setOnAction(e -> play(false));
        random.setOnAction(e -> play(true));
        HBox controls = new HBox(12, all, random);
        VBox info = new VBox(14, label("좋아하는 곡", "favorites-title"), count, controls);
        info.setAlignment(Pos.CENTER_LEFT);
        HBox hero = new HBox(30, art, info);
        hero.setAlignment(Pos.CENTER_LEFT);
        hero.getStyleClass().add("favorites-hero");
        search.setPromptText("좋아하는 곡에서 검색");
        search.setId("favoritesSearch");
        search.setPrefWidth(360);
        search.setMinWidth(100);
        search.setMaxWidth(440);
        HBox.setHgrow(search, Priority.ALWAYS);
        ToggleGroup sortingGroup = new ToggleGroup();
        HBox sort = new HBox(8);
        int index = 0;
        for (String title : List.of("최근 추가순", "제목순", "가수순")) {
            int value = index++;
            ToggleButton b = new ToggleButton(title);
            b.setId("favoritesSort" + value);
            b.getStyleClass().add("home-period");
            b.setToggleGroup(sortingGroup);
            b.setSelected(value == 0);
            b.setOnAction(e -> {
                b.setSelected(true);
                sorting = value;
                refresh();
            });
            sort.getChildren().add(b);
        }
        Region space = new Region();
        HBox.setHgrow(space, Priority.ALWAYS);
        HBox filter = new HBox(16, search, space, sort);
        filter.setAlignment(Pos.CENTER_LEFT);
        table.setId("favoritesTable");
        table.getStyleClass().add("music-list");
        table.setFixedCellSize(76);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        VBox.setVgrow(table, Priority.ALWAYS);
        table.setMinHeight(140);
        var number = column("#", 48);
        number.setCellFactory(c ->
                new TableCell<>() {
                    protected void updateItem(FavoriteEntry item, boolean empty) {
                        super.updateItem(item, empty);
                        setText(empty ? null : String.format("%02d", getIndex() + 1));
                    }
                });
        fixed(number, 48);
        var track = column("곡 정보", 380);
        track.setCellFactory(c ->
                new TableCell<>() {
                    protected void updateItem(FavoriteEntry item, boolean empty) {
                        super.updateItem(item, empty);
                        setGraphic(null);
                        if (empty || item == null) return;
                        var song = item.song();
                        var cover = new HomeAlbumCover(song, 52, artwork);
                        var title = label(song.title(), "row-title");
                        var artist = label(Objects.toString(song.artist(), "아티스트 정보 없음"), "muted");
                        title.setMaxWidth(Double.MAX_VALUE);
                        artist.setMaxWidth(Double.MAX_VALUE);
                        VBox text = new VBox(5, title, artist);
                        text.setMinWidth(0);
                        HBox.setHgrow(text, Priority.ALWAYS);
                        HBox row = new HBox(14, cover, text);
                        row.setAlignment(Pos.CENTER_LEFT);
                        row.prefWidthProperty().bind(widthProperty().subtract(20));
                        setGraphic(row);
                        setTooltip(new Tooltip(song.title()));
                    }
                });
        var duration = column("시간", 70);
        fixed(duration, 70);
        duration.setCellFactory(c ->
                textCell(i ->
                        String.format(
                                "%02d:%02d",
                                i.song().durationMs() / 60000, i.song().durationMs() / 1000 % 60)));
        var date = column("추가한 날짜", 110);
        fixed(date, 110);
        date.setCellFactory(c ->
                textCell(i ->
                        DateTimeFormatter.ofPattern("yyyy.MM.dd")
                                .withZone(ZoneId.of("Asia/Seoul"))
                                .format(Instant.ofEpochMilli(i.addedAt()))));
        var actions = column("", 90);
        fixed(actions, 90);
        actions.setCellFactory(c ->
                new TableCell<>() {
                    protected void updateItem(FavoriteEntry item, boolean empty) {
                        super.updateItem(item, empty);
                        setGraphic(null);
                        if (empty || item == null) return;
                        Button like = state.button(item.song());
                        like.setId("favoriteSong" + item.song().id());
                        MenuButton more = new MenuButton();
                        SVGPath dots = new SVGPath();
                        dots.setContent(
                                "M3 10A1 1 0 1 0 3 12A1 1 0 1 0 3 10 M10 10A1 1 0 1 0 10 12A1 1 0 1"
                                    + " 0 10 10 M17 10A1 1 0 1 0 17 12A1 1 0 1 0 17 10");
                        more.setGraphic(dots);
                        more.setId("favoriteMore" + item.song().id());
                        more.getStyleClass().add("icon-button");
                        more.setAccessibleText("곡 메뉴");
                        MenuItem add = new MenuItem("개인 재생목록에 추가"), room = new MenuItem("음악방에 공유");
                        add.setOnAction(e -> save.accept(item.song()));
                        room.setOnAction(e -> share.accept(item.song()));
                        more.getItems().addAll(add, room);
                        HBox row = new HBox(3, like, more);
                        row.setAlignment(Pos.CENTER);
                        setGraphic(row);
                    }
                });
        table.getColumns().addAll(number, track, duration, date, actions);
        table.setOnMouseClicked(e -> {
            if (e.getClickCount() != 2) return;
            for (Node n = e.getTarget() instanceof Node node ? node : null;
                    n != null && n != table;
                    n = n.getParent()) if (n instanceof ButtonBase) return;
            selected();
        });
        table.setOnKeyPressed(e -> {
            if (e.getCode() == javafx.scene.input.KeyCode.ENTER) selected();
        });
        state.items()
                .addListener(
                        (ListChangeListener<FavoriteEntry>)
                                c -> {
                                    refresh();
                                    all.setDisable(table.getItems().isEmpty());
                                    random.setDisable(table.getItems().isEmpty());
                                });
        search.textProperty()
                .addListener((o, a, b) -> {
                    refresh();
                    all.setDisable(table.getItems().isEmpty());
                    random.setDisable(table.getItems().isEmpty());
                });
        Button explore = new Button("음악 찾아보기");
        explore.setOnAction(e -> discover.run());
        VBox empty =
                new VBox(
                        12,
                        label("마음에 드는 음악에 하트를 눌러보세요", "section-title"),
                        label("검색 결과가 없거나 아직 좋아하는 곡이 없습니다.", "muted"),
                        explore);
        empty.setAlignment(Pos.CENTER);
        table.setPlaceholder(empty);
        getChildren().addAll(heading, hero, filter, table);
        all.setDisable(true);
        random.setDisable(true);
        refresh();
    }

    private void selected() {
        var row = table.getSelectionModel().getSelectedItem();
        if (row != null) {
            var songs = new ArrayList<Song>();
            songs.add(row.song());
            table.getItems().stream()
                    .map(FavoriteEntry::song)
                    .filter(s -> s.id() != row.song().id())
                    .forEach(songs::add);
            play.accept(songs, false);
        }
    }

    private void play(boolean random) {
        var songs = table.getItems().stream().map(FavoriteEntry::song).toList();
        if (!songs.isEmpty()) play.accept(songs, random);
    }

    private void refresh() {
        String q = search.getText().strip().toLowerCase(Locale.ROOT);
        Comparator<FavoriteEntry> order =
                switch (sorting) {
                    case 1 ->
                            Comparator.comparing(
                                    e -> e.song().title(), String.CASE_INSENSITIVE_ORDER);
                    case 2 ->
                            Comparator.comparing(
                                    e -> Objects.toString(e.song().artist(), ""),
                                    String.CASE_INSENSITIVE_ORDER);
                    default -> Comparator.comparingLong(FavoriteEntry::addedAt).reversed();
                };
        table.getItems()
                .setAll(
                        state.items().stream()
                                .filter(e ->
                                        (e.song().title()
                                                        + " "
                                                        + Objects.toString(e.song().artist(), ""))
                                                .toLowerCase(Locale.ROOT)
                                                .contains(q))
                                .sorted(order.thenComparingLong(e -> e.song().id()))
                                .toList());
        count.setText("저장한 곡 " + state.items().size() + "곡");
    }

    private static Label label(String text, String css) {
        var l = new Label(text);
        l.getStyleClass().add(css);
        l.setMinWidth(0);
        return l;
    }

    private static TableColumn<FavoriteEntry, FavoriteEntry> column(String text, double width) {
        var c = new TableColumn<FavoriteEntry, FavoriteEntry>(text);
        c.setPrefWidth(width);
        c.setSortable(false);
        c.setReorderable(false);
        c.setCellValueFactory(v -> new ReadOnlyObjectWrapper<>(v.getValue()));
        return c;
    }

    private static void fixed(TableColumn<?, ?> c, double width) {
        c.setMinWidth(width);
        c.setMaxWidth(width);
    }

    private static TableCell<FavoriteEntry, FavoriteEntry> textCell(
            Function<FavoriteEntry, String> format) {
        return new TableCell<>() {
            protected void updateItem(FavoriteEntry item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : format.apply(item));
            }
        };
    }
}
