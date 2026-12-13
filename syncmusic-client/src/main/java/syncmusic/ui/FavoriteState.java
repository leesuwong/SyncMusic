package syncmusic.ui;

import javafx.animation.*;
import javafx.collections.*;
import javafx.css.PseudoClass;
import javafx.scene.control.*;
import javafx.scene.shape.SVGPath;
import javafx.util.Duration;

import syncmusic.Message;
import syncmusic.model.*;

import java.util.*;
import java.util.function.*;

/**
 * One per authenticated client. Explicit desired state and a single in-flight write coalesce
 * clicks.
 */
public final class FavoriteState {
    private record Intent(Song song, boolean selected) {}

    private final Map<String, FavoriteEntry> confirmed = new LinkedHashMap<>();
    private final Map<String, Intent> desired = new LinkedHashMap<>();
    private final Map<Button, Supplier<Song>> buttons = new WeakHashMap<>();
    private final ObservableList<FavoriteEntry> items = FXCollections.observableArrayList();
    private final Function<Message, Boolean> send;
    private final Consumer<String> status;
    private final PauseTransition timeout = new PauseTransition(Duration.seconds(10));
    private boolean connected, loaded;
    private String request, key;
    private Intent sent;

    public FavoriteState(Function<Message, Boolean> send, Consumer<String> status) {
        this.send = send;
        this.status = status;
        timeout.setOnFinished(e -> {
            fail("좋아요 응답을 확인하지 못했습니다. 상태를 다시 불러옵니다.");
            reload();
        });
    }

    public ObservableList<FavoriteEntry> items() {
        return items;
    }

    public static String key(Song song) {
        return song.online() ? "AUDIUS:" + song.externalId() : "ID:" + song.id();
    }

    public boolean selected(Song song) {
        if (song == null) return false;
        var i = desired.get(key(song));
        return i == null ? confirmed.containsKey(key(song)) : i.selected();
    }

    public void connected() {
        clear();
        connected = true;
        reload();
    }

    public void disconnected() {
        connected = false;
        loaded = false;
        desired.clear();
        request = null;
        sent = null;
        timeout.stop();
        publish();
    }

    public void clear() {
        disconnected();
        confirmed.clear();
        publish();
    }

    public void reload() {
        if (connected) send.apply(Message.command("FAVORITES").identified());
    }

    public void toggle(Song song) {
        if (song == null) return;
        if (!connected || !loaded) {
            status.accept("로그인 후 좋아요 상태를 불러와 주세요.");
            return;
        }
        desired.put(key(song), new Intent(song, !selected(song)));
        publish();
        pump();
    }

    private void pump() {
        if (request != null || !connected || desired.isEmpty()) return;
        key = desired.keySet().iterator().next();
        sent = desired.get(key);
        // Already converged (e.g. two clicks while another song was being saved).
        if (confirmed.containsKey(key) == sent.selected()) {
            desired.remove(key);
            publish();
            pump();
            return;
        }
        Message message =
                sent.song().online() && sent.song().id() <= 0
                        ? Message.notice("IMPORT_ONLINE", sent.song().externalId(), "favorite")
                                .identified()
                        : Message.item("SET_FAVORITE", sent.song().id(), 0).identified();
        if (message.type().equals("SET_FAVORITE"))
            message =
                    Message.notice(
                                    "SET_FAVORITE",
                                    Long.toString(sent.song().id()),
                                    Boolean.toString(sent.selected()))
                            .identified();
        request = message.requestId();
        timeout.playFromStart();
        if (!send.apply(message)) fail("좋아요를 저장하지 못했습니다. 서버 연결을 확인하세요.");
    }

    public boolean receive(Message m) {
        boolean own =
                request != null && (request.equals(m.requestId()) || request.equals(m.name()));
        if (own && (m.type().equals("ERROR") || m.type().equals("ONLINE_ERROR"))) {
            fail(m.text());
            return true;
        }
        if (own && m.type().equals("ONLINE_IMPORTED")) {
            var latest = desired.get(key);
            if (latest != null) desired.put(key, new Intent(m.song(), latest.selected()));
            request = null;
            sent = null;
            timeout.stop();
            pump();
            return true;
        }
        if (!m.type().equals("FAVORITES")) return false;
        try {
            var rows =
                    new com.fasterxml.jackson.databind.ObjectMapper()
                            .readValue(m.text(), FavoriteEntry[].class);
            confirmed.clear();
            for (var row : rows) confirmed.put(key(row.song()), row);
            loaded = true;
            if (own) {
                var latest = desired.get(key);
                if (latest != null && latest.selected() == sent.selected()) desired.remove(key);
                request = null;
                sent = null;
                timeout.stop();
            }
            publish();
            pump();
        } catch (Exception e) {
            fail("좋아요 상태를 읽지 못했습니다.");
        }
        return true;
    }

    private void fail(String message) {
        request = null;
        sent = null;
        desired.clear();
        timeout.stop();
        publish();
        status.accept(message);
    }

    private void publish() {
        var visible = new LinkedHashMap<>(confirmed);
        desired.forEach((k, i) -> {
            if (!i.selected()) visible.remove(k);
            else visible.putIfAbsent(k, new FavoriteEntry(i.song(), System.currentTimeMillis()));
        });
        var next = List.copyOf(visible.values());
        if (!items.equals(next)) items.setAll(next);
        refresh();
    }

    public Button button(Song song) {
        Button b = new Button();
        bind(b, () -> song);
        return b;
    }

    public void bind(Button button, Supplier<Song> song) {
        if (!button.getStyleClass().contains("icon-button"))
            button.getStyleClass().add("icon-button");
        button.getStyleClass().add("favorite-button");
        SVGPath heart = new SVGPath();
        heart.setContent("M12 21C10 19 2 13 2 7C2 1 9 0 12 5C15 0 22 1 22 7C22 13 14 19 12 21Z");
        heart.getStyleClass().add("favorite-glyph");
        button.setGraphic(heart);
        buttons.put(button, song);
        button.setOnAction(e -> {
            e.consume();
            toggle(song.get());
            ScaleTransition pulse =
                    (ScaleTransition)
                            button.getProperties()
                                    .computeIfAbsent(
                                            "favoritePulse",
                                            k -> {
                                                var a =
                                                        new ScaleTransition(
                                                                Duration.millis(110), button);
                                                a.setFromX(1);
                                                a.setFromY(1);
                                                a.setToX(1.16);
                                                a.setToY(1.16);
                                                a.setCycleCount(2);
                                                a.setAutoReverse(true);
                                                return a;
                                            });
            pulse.stop();
            button.setScaleX(1);
            button.setScaleY(1);
            AnimationPolicy.play(button, pulse);
        });
        refresh();
    }

    public void refresh() {
        buttons.forEach((b, s) -> {
            Song song = s.get();
            boolean liked = selected(song);
            b.pseudoClassStateChanged(PseudoClass.getPseudoClass("liked"), liked);
            b.setDisable(song == null || !connected || !loaded);
            String text = liked ? "좋아요 취소" : "좋아요 등록";
            b.setAccessibleText(text);
            if (b.getTooltip() == null) b.setTooltip(new Tooltip(text));
            else b.getTooltip().setText(text);
        });
    }
}
