package syncmusic.controller;

import javafx.animation.PauseTransition;
import javafx.fxml.*;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

import syncmusic.Message;
import syncmusic.model.*;
import syncmusic.ui.Motion;

import java.io.IOException;
import java.util.Objects;
import java.util.function.*;

/** UI-thread search lifecycle; transport is supplied as an application port. */
public final class SearchController extends VBox {
    @FXML private VBox content;
    private final TextField query;
    private final TableView<Song> table;
    private final Label status;
    private final Button search;
    private final BooleanSupplier connected;
    private final Consumer<Message> send;
    private String request;
    private final PauseTransition timeout = new PauseTransition(Duration.seconds(30));

    public SearchController(
            TextField query,
            TableView<Song> table,
            Label status,
            Button search,
            BooleanSupplier connected,
            Consumer<Message> send) {
        this.query = query;
        this.table = table;
        this.status = status;
        this.search = search;
        this.connected = connected;
        this.send = send;
        var loader = new FXMLLoader(getClass().getResource("/syncmusic/view/search.fxml"));
        loader.setRoot(this);
        loader.setController(this);
        try {
            loader.load();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        timeout.setOnFinished(e -> {
            reset();
            status.setText("검색 시간이 초과됐습니다. 다시 검색하세요.");
        });
    }

    public void content(Node... nodes) {
        content.getChildren().setAll(nodes);
    }

    public void search() {
        String text = query.getText().strip();
        if (text.isEmpty() || text.length() > 120) {
            status.setText("검색어는 1~120자로 입력하세요.");
            return;
        }
        if (!connected.getAsBoolean()) {
            status.setText("서버에 로그인한 후 검색하세요.");
            return;
        }
        Message message = Message.notice("SEARCH_ONLINE", null, text).identified();
        request = message.requestId();
        Motion.loading(search, true);
        table.getItems().clear();
        status.setText("검색 중…");
        timeout.playFromStart();
        send.accept(message);
    }

    public boolean receive(Message message) {
        if (request == null || !Objects.equals(request, message.requestId())) return false;
        if (message.type().equals("ERROR")) {
            reset();
            status.setText(message.text());
            return true;
        }
        if (!message.type().equals("SEARCH_RESULTS")) return false;
        reset();
        table.getItems().setAll(message.playlist().stream().map(PlaylistItem::song).toList());
        status.setText(
                table.getItems().isEmpty()
                        ? "재생 가능한 공개곡이 없습니다. 다른 검색어를 입력하세요."
                        : table.getItems().size() + "곡 · Audius 제공");
        return true;
    }

    public void reset() {
        timeout.stop();
        request = null;
        Motion.loading(search, false);
    }
}
