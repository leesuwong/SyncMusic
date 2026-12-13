package syncmusic.controller;

import javafx.fxml.*;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;

import syncmusic.MusicClient;
import syncmusic.network.Transport;

import java.io.IOException;
import java.util.function.Supplier;

/** Connection policy controls; JavaFX callbacks never perform a blocking reconnect. */
public final class SettingsController extends VBox {
    @FXML private CheckBox reconnect;
    @FXML private Button retry;
    @FXML private Label security;
    private final Supplier<MusicClient> client;

    public SettingsController(Supplier<MusicClient> client) {
        this.client = client;
        var loader =
                new FXMLLoader(getClass().getResource("/syncmusic/view/settings-connection.fxml"));
        loader.setRoot(this);
        loader.setController(this);
        try {
            loader.load();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        reconnect.setOnAction(e -> {
            var current = client.get();
            if (current != null) current.setReconnectEnabled(reconnect.isSelected());
        });
        retry.setOnAction(e -> {
            var current = client.get();
            if (current != null) current.reconnectNow();
        });
        update();
    }

    public void apply(MusicClient current) {
        current.setReconnectEnabled(reconnect.isSelected());
        update();
    }

    public void update() {
        var current = client.get();
        boolean online = current != null && current.isConnected();
        retry.setDisable(current == null || current.isClosed() || online);
        try {
            security.setText(
                    Transport.plain()
                            ? "개발 모드 · localhost 평문"
                            : online ? "TLS 보안 연결 · 인증서 검증됨" : "TLS 보안 연결 · 연결 대기");
        } catch (IOException e) {
            security.setText("전송 방식 설정을 확인하세요.");
        }
    }
}
