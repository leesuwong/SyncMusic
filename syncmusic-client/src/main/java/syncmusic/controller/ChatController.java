package syncmusic.controller;

import javafx.application.Platform;
import javafx.geometry.*;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** 가상 셀, 가변 높이, 읽던 위치 유지. 오래된 항목은 메시지 단위로만 정리합니다. */
public class ChatController extends VBox {
    public record Entry(
            String id,
            String sender,
            String text,
            Instant time,
            boolean mine,
            boolean system,
            boolean host) {}

    @javafx.fxml.FXML private ListView<Entry> list;
    @javafx.fxml.FXML private Button unread;
    private final Set<String> seen = new LinkedHashSet<>();
    private boolean following = true;
    private int unreadCount;
    private static final DateTimeFormatter CLOCK =
            DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.of("Asia/Seoul"));

    public ChatController() {
        try {
            javafx.fxml.FXMLLoader loader =
                    new javafx.fxml.FXMLLoader(getClass().getResource("/syncmusic/view/chat.fxml"));
            loader.setRoot(this);
            loader.setController(this);
            loader.load();
        } catch (java.io.IOException e) {
            throw new IllegalStateException("채팅 화면을 불러오지 못했습니다.", e);
        }
        setSpacing(5);
        setMinSize(0, 65);
        setPrefHeight(160);
        list.setId("chatMessages");
        list.setMinSize(0, 0);
        list.setFixedCellSize(-1);
        list.getStyleClass().add("chat-messages");
        list.setPlaceholder(new Label("같이 듣고, 이야기해 보세요."));
        list.setCellFactory(v ->
                new ListCell<>() {
                    private final Label sender = new Label(),
                            body = new Label(),
                            time = new Label();
                    private final VBox bubble = new VBox(5, new HBox(8, sender, time), body);

                    {
                        body.setWrapText(true);
                        body.setMinWidth(0);
                        body.setMinHeight(Region.USE_PREF_SIZE);
                        bubble.prefWidthProperty().bind(list.widthProperty().subtract(44));
                        bubble.maxWidthProperty().bind(bubble.prefWidthProperty());
                        bubble.setMinHeight(Region.USE_PREF_SIZE);
                        body.prefWidthProperty().bind(bubble.prefWidthProperty().subtract(26));
                        body.maxWidthProperty().bind(body.prefWidthProperty());
                        sender.setMinWidth(0);
                        sender.maxWidthProperty().bind(body.prefWidthProperty().subtract(62));
                        sender.setTextOverrun(OverrunStyle.ELLIPSIS);
                        time.getStyleClass().add("chat-time");
                        time.setMinWidth(Region.USE_PREF_SIZE);
                        body.getStyleClass().add("chat-body");
                        sender.getStyleClass().add("row-title");
                        bubble.getStyleClass().add("chat-bubble");
                        setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
                        setPrefWidth(0);
                    }

                    @Override
                    protected void updateItem(Entry entry, boolean empty) {
                        super.updateItem(entry, empty);
                        if (empty || entry == null) {
                            setGraphic(null);
                            return;
                        }
                        sender.setText(entry.sender());
                        if (entry.host()) {
                            var crown = new javafx.scene.shape.SVGPath();
                            crown.setContent("M1 4L4 8L8 2L12 8L15 4L13 13H3Z");
                            crown.setFill(javafx.scene.paint.Color.TRANSPARENT);
                            crown.getStyleClass().add("chat-crown");
                            sender.setGraphic(crown);
                        } else sender.setGraphic(null);
                        body.setText(entry.text());
                        time.setText(CLOCK.format(entry.time()));
                        setAlignment(entry.mine() ? Pos.TOP_RIGHT : Pos.TOP_LEFT);
                        bubble.getStyleClass().removeAll("chat-mine", "chat-system");
                        if (entry.system()) bubble.getStyleClass().add("chat-system");
                        else if (entry.mine()) bubble.getStyleClass().add("chat-mine");
                        setGraphic(bubble);
                    }
                });
        unread.setVisible(false);
        unread.managedProperty().bind(unread.visibleProperty());
        unread.setId("newChatMessagesButton");
        unread.setMaxWidth(Double.MAX_VALUE);
        unread.setOnAction(e -> latest());
        VBox.setVgrow(list, Priority.ALWAYS);
        list.skinProperty()
                .addListener((o, a, b) ->
                        Platform.runLater(() -> {
                            list.applyCss();
                            for (Node node : list.lookupAll(".scroll-bar"))
                                if (node instanceof ScrollBar bar
                                        && bar.getOrientation() == Orientation.VERTICAL)
                                    bar.valueProperty()
                                            .addListener((p, old, value) ->
                                                    following =
                                                            bar.getMax() <= bar.getMin()
                                                                    || value.doubleValue()
                                                                            >= bar.getMax() - .015);
                        }));
    }

    public void add(Entry entry) {
        if (!seen.add(entry.id())) return;
        boolean scroll = following || list.getItems().isEmpty();
        list.getItems().add(entry);
        if (list.getItems().size() > 500) {
            Entry old = list.getItems().remove(0);
            seen.remove(old.id());
        }
        if (scroll) Platform.runLater(this::latest);
        else {
            unreadCount++;
            unread.setText("새 메시지 " + unreadCount + "개 ↓");
            unread.setVisible(true);
        }
    }

    public void latest() {
        list.scrollTo(list.getItems().size() - 1);
        list.layout();
        for (Node node : list.lookupAll(".scroll-bar"))
            if (node instanceof ScrollBar bar && bar.getOrientation() == Orientation.VERTICAL)
                bar.setValue(bar.getMax());
        following = true;
        unreadCount = 0;
        unread.setVisible(false);
    }

    public void clear() {
        list.getItems().clear();
        seen.clear();
        following = true;
        unreadCount = 0;
        unread.setVisible(false);
    }

    public List<Entry> entries() {
        return List.copyOf(list.getItems());
    }

    public String getText() {
        return String.join(
                "\n", list.getItems().stream().map(e -> e.sender() + ": " + e.text()).toList());
    }
}
