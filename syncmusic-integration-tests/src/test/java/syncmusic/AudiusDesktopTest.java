package syncmusic;

import static org.junit.jupiter.api.Assertions.*;

import static syncmusic.DesktopSmokeTest.*;

import javafx.application.Platform;
import javafx.scene.control.*;
import javafx.stage.*;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.file.*;
import java.util.concurrent.*;

/** 외부 Audius 연결을 포함하므로 기본 테스트와 별도의 JVM에서 명시적으로 실행합니다. */
@EnabledIfSystemProperty(named = "syncmusic.audius", matches = "true")
class AudiusDesktopTest {
    @Test
    @Timeout(160)
    void searchesStreamsSavesAndSharesRealOnlineAudio() throws Exception {
        TestDatabase db = new TestDatabase();
        db.reset();
        Path dir = Files.createDirectories(Path.of("target", "desktop-smoke"));
        System.setProperty("javafx.cachedir", dir.resolve("native").toAbsolutePath().toString());
        CountDownLatch started = new CountDownLatch(1);
        Platform.startup(started::countDown);
        assertTrue(started.await(8, TimeUnit.SECONDS));
        SyncMusicApp[] apps = new SyncMusicApp[2];
        Stage[] stages = new Stage[2];
        MusicServer server = new MusicServer("127.0.0.1", 0, db.store);
        try {
            fx(() -> {
                for (int i = 0; i < 2; i++) {
                    System.setProperty(
                            "syncmusic.data",
                            Files.createTempDirectory(dir, "audius-profile-").toString());
                    System.setProperty(
                            "syncmusic.cache",
                            Files.createTempDirectory(dir, "audius-cache-").toString());
                    apps[i] = new SyncMusicApp();
                    stages[i] = new Stage();
                    apps[i].start(stages[i]);
                    field(stages[i], "portField").setText(Integer.toString(server.port()));
                    field(stages[i], "usernameField").setText("audius_tester_" + i);
                    field(stages[i], "passwordField").setText("TestPassword9!");
                    field(stages[i], "nameField").setText(i == 0 ? "나" : "친구");
                    db.store.register(
                            field(stages[i], "usernameField").getText(),
                            "TestPassword9!",
                            field(stages[i], "nameField").getText());
                    button(stages[i], "connectButton").fire();
                }
                return null;
            });
            waitFor(() -> value(apps[0], "files") != null && value(apps[1], "files") != null);
            fx(() -> {
                button(stages[0], "onlinePageButton").fire();
                field(stages[0], "onlineSearchField").setText("lofi type beat");
                button(stages[0], "onlineSearchButton").fire();
                return null;
            });
            waitFor(() ->
                    !((TableView<?>) stages[0].getScene().lookup("#onlineResults"))
                            .getItems()
                            .isEmpty());
            fx(() -> {
                var results =
                        (TableView<syncmusic.model.Song>)
                                stages[0].getScene().lookup("#onlineResults");
                results.getSelectionModel()
                        .select(
                                results.getItems().stream()
                                        .filter(s -> s.externalId().equals("ng9rl"))
                                        .findFirst()
                                        .orElse(results.getItems().get(0)));
                button(stages[0], "onlinePlayButton").fire();
                return null;
            });
            waitFor(() -> playing(apps[0]));
            waitFor(() -> player(apps[0]).getCurrentTime().toMillis() > 1200);
            fx(() -> {
                seek(apps[0], 45000);
                return null;
            });
            waitFor(() -> player(apps[0]).getCurrentTime().toMillis() > 45000);
            assertEquals(0, db.scalar("SELECT COUNT(*) FROM song_files"));
            assertEquals(1, db.scalar("SELECT COUNT(*) FROM songs WHERE source='AUDIUS'"));
            fx(() -> {
                capture(stages[0], "audius-search.png");
                return null;
            });
            dialog(
                    stages[0],
                    () -> button(stages[0], "onlineSaveButton").fire(),
                    pane -> ((Button) pane.lookupButton(ButtonType.OK)).fire());
            waitFor(() -> table(stages[0], "personalPlaylist").getItems().size() == 1);
            assertEquals(1, db.scalar("SELECT COUNT(*) FROM songs WHERE source='AUDIUS'"));
            fx(() -> {
                button(stages[0], "roomsPageButton").fire();
                field(stages[0], "roomNameField").setText("인터넷 음악 함께 듣기");
                button(stages[0], "createRoomButton").fire();
                return null;
            });
            waitFor(() ->
                    ((ListView<?>) stages[1].getScene().lookup("#roomList")).getItems().size()
                            == 1);
            fx(() -> {
                ((ListView<?>) stages[1].getScene().lookup("#roomList"))
                        .getSelectionModel()
                        .selectFirst();
                button(stages[1], "joinRoomButton").fire();
                return null;
            });
            waitFor(() -> value(apps[1], "roomId") != null);
            fx(() -> {
                button(stages[0], "onlinePageButton").fire();
                button(stages[0], "onlineShareButton").fire();
                return null;
            });
            waitFor(() ->
                    playing(apps[0])
                            && playing(apps[1])
                            && !Boolean.TRUE.equals(value(apps[0], "personalMode")));
            fx(() -> {
                button(stages[0], "roomsPageButton").fire();
                seek(apps[0], 90000);
                return null;
            });
            waitFor(() ->
                    player(apps[0]).getCurrentTime().toMillis() > 90000
                            && player(apps[1]).getCurrentTime().toMillis() > 90000
                            && Math.abs(
                                            player(apps[0]).getCurrentTime().toMillis()
                                                    - player(apps[1]).getCurrentTime().toMillis())
                                    < 700);
            fx(() -> {
                button(stages[0], "serverPlayButton").fire();
                return null;
            });
            waitFor(() ->
                    player(apps[1]).getStatus() == javafx.scene.media.MediaPlayer.Status.PAUSED);
            fx(() -> {
                button(stages[0], "serverPlayButton").fire();
                return null;
            });
            waitFor(() -> playing(apps[0]) && playing(apps[1]));
            assertEquals(
                    1,
                    db.scalar("SELECT COUNT(*) FROM play_history WHERE playback_type='PERSONAL'"));
            assertEquals(
                    1, db.scalar("SELECT COUNT(*) FROM play_history WHERE playback_type='SHARED'"));
            assertEquals(0, db.scalar("SELECT COUNT(*) FROM song_files"));
            try (MusicServer restarted =
                    new MusicServer("127.0.0.1", 0, new syncmusic.db.JdbcMusicStore(db.db))) {
                assertEquals(
                        "AUDIUS",
                        db.store
                                .rooms()
                                .playlist((String) value(apps[0], "roomId"))
                                .get(0)
                                .song()
                                .source());
            }
        } catch (Exception | AssertionError failure) {
            fx(() -> {
                for (int i = 0; i < 2; i++)
                    if (apps[i] != null) {
                        System.out.println(
                                "AUDIUS_DIAGNOSTIC "
                                        + i
                                        + " "
                                        + ((Label) value(apps[i], "onlineStatus")).getText()
                                        + " / "
                                        + ((Label) value(apps[i], "status")).getText()
                                        + " / "
                                        + ((Label) value(apps[i], "fileStatus")).getText()
                                        + " / state="
                                        + value(apps[i], "state")
                                        + " / personal="
                                        + value(apps[i], "personalMode")
                                        + " / ready="
                                        + value(apps[i], "ready")
                                        + " / "
                                        + (player(apps[i]) == null
                                                ? "no player"
                                                : player(apps[i]).getStatus()
                                                        + " "
                                                        + player(apps[i]).getError()));
                        capture(stages[i], "audius-debug-" + i + ".png");
                    }
                return null;
            });
            throw failure;
        } finally {
            server.close();
            fx(() -> {
                for (int i = 0; i < 2; i++) {
                    if (apps[i] != null) apps[i].stop();
                    if (stages[i] != null) stages[i].close();
                }
                return null;
            });
            Platform.exit();
            db.db.close();
        }
    }

    private static void seek(SyncMusicApp app, double millis) {
        Slider slider =
                Boolean.TRUE.equals(value(app, "personalMode"))
                        ? (Slider) value(app, "seek")
                        : (Slider) ((javafx.scene.Node) value(app, "roomPage")).lookup("#roomSeek");
        slider.setValue(millis);
        javafx.event.Event.fireEvent(
                slider,
                new javafx.scene.input.KeyEvent(
                        javafx.scene.input.KeyEvent.KEY_RELEASED,
                        "",
                        "",
                        javafx.scene.input.KeyCode.RIGHT,
                        false,
                        false,
                        false,
                        false));
    }
}
