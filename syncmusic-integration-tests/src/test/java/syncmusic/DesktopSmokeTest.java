package syncmusic;

import static org.junit.jupiter.api.Assertions.*;

import javafx.application.Platform;
import javafx.event.Event;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.media.MediaPlayer;
import javafx.stage.*;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import syncmusic.model.*;

import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

import javax.imageio.ImageIO;

@EnabledIfSystemProperty(named = "syncmusic.desktop", matches = "true")
class DesktopSmokeTest {
    @Test
    @Timeout(220)
    void twoWindowsUseDatabaseAudioAndIndependentPlayback() throws Exception {
        TestDatabase db = new TestDatabase();
        db.reset();
        Path dir = Files.createDirectories(Path.of("target", "desktop-smoke")).toAbsolutePath();
        System.setProperty("javafx.cachedir", dir.resolve("native").toString());
        List<File> audio = new ArrayList<>();
        for (int i = 1; i <= 3; i++) audio.add(TestDatabase.wav(dir, i, 30000 + i * 1000).toFile());
        CountDownLatch started = new CountDownLatch(1);
        Platform.startup(started::countDown);
        assertTrue(started.await(8, TimeUnit.SECONDS));
        SyncMusicApp[] apps = new SyncMusicApp[2];
        Stage[] stages = new Stage[2];
        try (MusicServer server = new MusicServer("127.0.0.1", 0, db.store)) {
            fx(() -> {
                for (int i = 0; i < 2; i++) {
                    System.setProperty(
                            "syncmusic.data",
                            Files.createTempDirectory(dir, "profile-").toString());
                    System.setProperty(
                            "syncmusic.cache",
                            Files.createTempDirectory(dir, "audio-cache-").toString());
                    apps[i] = new SyncMusicApp();
                    stages[i] = new Stage();
                    apps[i].start(stages[i]);
                    assertTrue(
                            ((javafx.scene.Node) value(apps[i], "homePage")).isVisible(),
                            "Glass design opens Home without replacing connection state");
                    if (i == 0) {
                        assertFalse(((javafx.scene.Node) value(apps[i], "mainRoot")).isVisible());
                        capture(stages[i], "auth-v6-login.png");
                        button(stages[i], "openReset").fire();
                        assertTrue(button(stages[i], "finishVerification").isDisabled());
                        capture(stages[i], "auth-v6-reset.png");
                        button(stages[i], "authBack").fire();
                        button(stages[i], "openSignup").fire();
                        capture(stages[i], "auth-v6-signup.png");
                        button(stages[i], "authBack").fire();
                    }
                    field(stages[i], "portField").setText(Integer.toString(server.port()));
                    field(stages[i], "usernameField").setText("desktop_" + i);
                    field(stages[i], "passwordField").setText("TestPassword9!");
                    field(stages[i], "nameField").setText(i == 0 ? "나" : "친구");
                    db.store.register(
                            field(stages[i], "usernameField").getText(),
                            "TestPassword9!",
                            field(stages[i], "nameField").getText());
                    button(stages[i], "connectButton").fire();
                }
                assertEquals(
                        "Pretendard",
                        ((Label) stages[0].getScene().lookup("#currentSong"))
                                .getFont()
                                .getFamily());
                return null;
            });
            waitFor(() -> value(apps[0], "files") != null && value(apps[1], "files") != null);
            waitFor(() -> stages[0].getScene().lookup("#homePage").getOpacity() == 1);
            fx(() -> {
                assertTrue(stages[0].getScene().lookup("#homeRecent").isVisible());
                capture(stages[0], "home.png");
                button(stages[0], "myPageButton").fire();
                button(stages[0], "homePageButton").fire();
                return null;
            });
            waitFor(() ->
                    stages[0].getScene().lookup("#homePage").isVisible()
                            && stages[0].getScene().lookup("#homePage").getOpacity() == 1);
            fx(() -> {
                assertFalse(((javafx.scene.Node) value(apps[0], "myPage")).isVisible());
                assertFalse(((javafx.scene.Node) value(apps[0], "roomPage")).isVisible());
                return null;
            });
            fx(() -> {
                field(stages[0], "roomNameField").setText("함께 듣는 밤");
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
                apps[0].importSharedFiles(audio);
                return null;
            });
            waitFor(() ->
                    table(stages[0], "sharedPlaylist").getItems().size() == 3
                            && table(stages[1], "sharedPlaylist").getItems().size() == 3);
            assertEquals(3, db.scalar("SELECT COUNT(*) FROM song_files"));
            fx(() -> {
                table(stages[0], "sharedPlaylist").getSelectionModel().selectFirst();
                enter(table(stages[0], "sharedPlaylist"));
                return null;
            });
            waitFor(() -> playing(apps[0]) && playing(apps[1]));
            MediaPlayer beforeExpansion = fx(() -> player(apps[0]));
            fx(() -> {
                button(stages[0], "expandPlayerButton").fire();
                return null;
            });
            waitFor(() -> stages[0].getScene().lookup("#expandedPlayer").getOpacity() == 1);
            fx(() -> {
                assertSame(beforeExpansion, player(apps[0]));
                assertTrue(playing(apps[1]));
                capture(stages[0], "expanded-player.png");
                assertTrue(button(stages[0], "expandedPlayButton").isDisabled());
                button(stages[0], "expandedPlayButton").fire();
                assertTrue(playing(apps[1]));
                button(stages[0], "collapsePlayerButton").fire();
                button(stages[0], "serverPlayButton").fire();
                return null;
            });
            waitFor(() -> player(apps[1]).getStatus() == MediaPlayer.Status.PAUSED);
            fx(() -> {
                button(stages[0], "serverPlayButton").fire();
                return null;
            });
            waitFor(() -> playing(apps[0]) && playing(apps[1]));
            fx(() -> {
                button(stages[0], "expandPlayerButton").fire();
                stages[0].setWidth(1140);
                stages[0].setHeight(800);
                return null;
            });
            waitFor(() ->
                    stages[0].getScene().getWidth() < 1200
                            && stages[0].getScene().getHeight() < 850);
            fx(() -> {
                capture(stages[0], "expanded-compact.png");
                button(stages[0], "collapsePlayerButton").fire();
                button(stages[0], "expandPlayerButton").fire();
                Event.fireEvent(
                        stages[0].getScene(),
                        new KeyEvent(
                                KeyEvent.KEY_PRESSED,
                                "",
                                "",
                                KeyCode.ESCAPE,
                                false,
                                false,
                                false,
                                false));
                return null;
            });
            waitFor(() -> !stages[0].getScene().lookup("#expandedPlayer").isVisible());
            fx(() -> {
                stages[0].setWidth(1400);
                stages[0].setHeight(920);
                button(stages[0], "myPageButton").fire();
                button(stages[0], "onlinePageButton").fire();
                button(stages[0], "roomsPageButton").fire();
                return null;
            });
            waitFor(() ->
                    ((javafx.scene.layout.VBox) value(apps[0], "roomPage")).getOpacity() == 1
                            && !((javafx.scene.layout.VBox) value(apps[0], "myPage")).isVisible());
            fx(() -> {
                assertSame(beforeExpansion, player(apps[0]));
                assertTrue(playing(apps[1]));
                return null;
            });
            fx(() -> {
                assertTrue(player(apps[0]).getMedia().getSource().contains("audio-cache-"));
                assertTrue(player(apps[1]).getMedia().getSource().contains("audio-cache-"));
                assertTrue(button(stages[0], "personalPlayButton").isDisabled());
                assertFalse(button(stages[0], "serverPlayButton").isDisabled());
                assertTrue(button(stages[1], "serverPlayButton").isDisabled());
                for (String id :
                        List.of(
                                "previousButton",
                                "nextButton",
                                "openQueueButton",
                                "shareTrackButton")) {
                    assertEquals("", button(stages[0], id).getText());
                    assertNotNull(button(stages[0], id).getGraphic());
                    assertNotNull(button(stages[0], id).getTooltip());
                }
                return null;
            });
            dialog(
                    stages[0],
                    () -> button(stages[0], "saveAllSharedButton").fire(),
                    pane -> ((Button) pane.lookupButton(ButtonType.OK)).fire());
            waitFor(() -> table(stages[0], "personalPlaylist").getItems().size() == 3);
            long serverRevision = fx(() -> ((Message) value(apps[1], "state")).revision());
            MediaPlayer oldShared = fx(() -> player(apps[0]));
            fx(() -> {
                button(stages[0], "myPageButton").fire();
                table(stages[0], "personalPlaylist").getSelectionModel().select(1);
                enter(table(stages[0], "personalPlaylist"));
                return null;
            });
            waitFor(() -> playing(apps[0]) && Boolean.TRUE.equals(value(apps[0], "personalMode")));
            fx(() -> {
                assertEquals(MediaPlayer.Status.DISPOSED, oldShared.getStatus());
                assertTrue(playing(apps[1]));
                button(stages[0], "personalPlayButton").fire();
                return null;
            });
            waitFor(() -> player(apps[0]).getStatus() == MediaPlayer.Status.PAUSED);
            fx(() -> {
                assertTrue(playing(apps[1]));
                assertEquals(serverRevision, ((Message) value(apps[1], "state")).revision());
                var sharedLp =
                        ((syncmusic.controller.RoomControlsController)
                                        value(apps[0], "roomControls"))
                                .lp();
                assertEquals(
                        Boolean.TRUE,
                        value(sharedLp, "playing"),
                        "Personal pause must not pause shared LP state");
                var peerLp =
                        ((syncmusic.controller.RoomControlsController)
                                        value(apps[1], "roomControls"))
                                .lp();
                assertEquals(javafx.animation.Animation.Status.RUNNING, peerLp.rotationStatus());
                button(stages[0], "personalPlayButton").fire();
                button(stages[0], "nextButton").fire();
                return null;
            });
            waitFor(() ->
                    playing(apps[0])
                            && ((Song) value(apps[0], "personalSong")).title().contains("3"));
            fx(() -> {
                button(stages[0], "previousButton").fire();
                return null;
            });
            waitFor(() ->
                    playing(apps[0])
                            && ((Song) value(apps[0], "personalSong")).title().contains("2"));
            fx(() -> {
                Slider seek = (Slider) value(apps[0], "seek");
                seek.setValue(6000);
                Event.fireEvent(
                        seek,
                        new KeyEvent(
                                KeyEvent.KEY_RELEASED,
                                "",
                                "",
                                KeyCode.RIGHT,
                                false,
                                false,
                                false,
                                false));
                field(stages[0], "chatField").setText("개인 재생 중에도 대화해요.");
                button(stages[0], "sendChatButton").fire();
                capture(stages[0], "personal.png");
                return null;
            });
            waitFor(() ->
                    ((syncmusic.ui.ChatView) stages[1].getScene().lookup("#messages"))
                            .getText()
                            .contains("개인 재생 중에도 대화해요."));
            String longChat =
                    "긴 한글과 emoji 🎵\n"
                            + "공백없는문자열".repeat(90)
                            + "\nhttps://example.com/"
                            + "path".repeat(35);
            fx(() -> {
                field(stages[0], "chatField").setText(longChat);
                button(stages[0], "sendChatButton").fire();
                return null;
            });
            waitFor(() ->
                    ((syncmusic.ui.ChatView) stages[1].getScene().lookup("#messages"))
                            .getText()
                            .contains(longChat));
            waitFor(() -> field(stages[0], "chatField").getText().isEmpty());
            fx(() -> {
                button(stages[1], "roomsPageButton").fire();
                return null;
            });
            waitFor(() ->
                    ((javafx.scene.layout.VBox) value(apps[1], "roomPage")).getOpacity() == 1);
            fx(() -> {
                capture(stages[1], "chat-long.png");
                field(stages[0], "chatField").setText("🎵".repeat(1001));
                button(stages[0], "sendChatButton").fire();
                assertEquals("🎵".repeat(1001), field(stages[0], "chatField").getText());
                field(stages[0], "chatField").clear();
                return null;
            });
            fx(() -> {
                assertEquals(serverRevision, ((Message) value(apps[1], "state")).revision());
                return null;
            });
            dialog(
                    stages[0],
                    () -> button(stages[0], "openQueueButton").fire(),
                    pane -> {
                        TabPane tabs = (TabPane) pane.getContent();
                        assertEquals("서버 재생목록", tabs.getTabs().get(0).getText());
                        assertEquals("개인 재생목록", tabs.getTabs().get(1).getText());
                        ((Button) pane.lookup("#dialogCloseButton")).fire();
                    });
            fx(() -> {
                button(stages[0], "returnSharedButton").fire();
                button(stages[0], "roomsPageButton").fire();
                return null;
            });
            waitFor(() -> playing(apps[0]) && !Boolean.TRUE.equals(value(apps[0], "personalMode")));
            waitFor(() ->
                    Math.abs(
                                    player(apps[0]).getCurrentTime().toMillis()
                                            - player(apps[1]).getCurrentTime().toMillis())
                            < 600);
            fx(() -> {
                Slider seek = (Slider) stages[0].getScene().lookup("#roomSeek");
                seek.setValue(12000);
                Event.fireEvent(
                        seek,
                        new KeyEvent(
                                KeyEvent.KEY_RELEASED,
                                "",
                                "",
                                KeyCode.RIGHT,
                                false,
                                false,
                                false,
                                false));
                return null;
            });
            waitFor(() -> player(apps[1]).getCurrentTime().toMillis() >= 12000);
            fx(() -> {
                button(stages[0], "serverPlayButton").fire();
                return null;
            });
            waitFor(() -> player(apps[1]).getStatus() == MediaPlayer.Status.PAUSED);
            long first = fx(() -> table(stages[0], "sharedPlaylist").getItems().get(0).id());
            if (Boolean.getBoolean("syncmusic.manualDrag")) {
                fx(() -> {
                    stages[0].setTitle("SyncMusic QA - drag first row onto second row");
                    stages[0].toFront();
                    capture(stages[0], "before-drag.png");
                    return null;
                });
                System.out.println("WAITING_FOR_DRAG: first row onto second row");
                long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(120);
                while (System.nanoTime() < end
                        && !fx(() ->
                                table(stages[0], "sharedPlaylist").getItems().get(1).id() == first))
                    Thread.sleep(100);
                assertEquals(
                        first, fx(() -> table(stages[0], "sharedPlaylist").getItems().get(1).id()));
            } else {
                fx(() -> {
                    MusicClient client = (MusicClient) value(apps[0], "client");
                    client.send(
                            Message.reorder(
                                            first,
                                            table(stages[0], "sharedPlaylist")
                                                    .getItems()
                                                    .get(1)
                                                    .id())
                                    .inRoom((String) value(apps[0], "roomId")));
                    return null;
                });
            }
            waitFor(() -> table(stages[1], "sharedPlaylist").getItems().get(1).id() == first);
            fx(() -> {
                assertNull(stages[0].getScene().lookup("#moveUpButton"));
                assertNull(stages[0].getScene().lookup("#moveDownButton"));
                capture(stages[0], "together.png");
                button(stages[0], "rankingPageButton").fire();
                capture(stages[0], "ranking.png");
                button(stages[0], "roomsPageButton").fire();
                stages[0].setWidth(1140);
                stages[0].setHeight(800);
                return null;
            });
            waitFor(() -> stages[0].getScene().getWidth() <= 1140);
            fx(() -> {
                capture(stages[0], "compact.png");
                var bar = stages[0].getScene().lookup("#playerBar");
                assertTrue(
                        bar.localToScene(bar.getBoundsInLocal()).getMinY()
                                > stages[0].getScene().getHeight() * .7);
                var chatPane = stages[0].getScene().lookup("#chatPane");
                assertTrue(chatPane.isVisible());
                table(stages[0], "sharedPlaylist").getSelectionModel().selectLast();
                button(stages[0], "sharedRemoveButton").fire();
                return null;
            });
            waitFor(() -> table(stages[1], "sharedPlaylist").getItems().size() == 2);
            Path shortSong = TestDatabase.wav(dir, 4, 2000);
            fx(() -> {
                apps[0].importFiles(List.of(shortSong.toFile()));
                return null;
            });
            waitFor(() -> table(stages[0], "personalPlaylist").getItems().size() == 4);
            fx(() -> {
                var list = table(stages[0], "personalPlaylist").getItems();
                var selected =
                        ((ListView<UserPlaylist>) stages[0].getScene().lookup("#collectionList"))
                                .getSelectionModel()
                                .getSelectedItem();
                ((MusicClient) value(apps[0], "client"))
                        .send(
                                Message.personalCommand(
                                        "REORDER_PERSONAL",
                                        selected.id(),
                                        list.get(3).id(),
                                        list.get(0).id(),
                                        null));
                return null;
            });
            waitFor(() ->
                    table(stages[0], "personalPlaylist")
                            .getItems()
                            .get(0)
                            .song()
                            .title()
                            .contains("4"));
            fx(() -> {
                button(stages[0], "myPageButton").fire();
                table(stages[0], "personalPlaylist").getSelectionModel().selectFirst();
                button(stages[0], "playPersonalButton").fire();
                return null;
            });
            waitFor(() ->
                    playing(apps[0])
                            && ((Song) value(apps[0], "personalSong")).title().contains("1"));
            dialog(
                    stages[0],
                    () -> button(stages[0], "createPlaylistButton").fire(),
                    pane -> {
                        ((TextField) pane.lookup(".text-field")).setText("개인 보관함");
                        ((Button) pane.lookupButton(ButtonType.OK)).fire();
                    });
            waitFor(() ->
                    ((ListView<?>) stages[0].getScene().lookup("#collectionList"))
                            .getItems().stream()
                                    .anyMatch(p -> ((UserPlaylist) p).name().equals("개인 보관함")));
            dialog(
                    stages[0],
                    () -> playlistMenu(stages[0], "renamePlaylistButton").fire(),
                    pane -> {
                        ((TextField) pane.lookup(".text-field")).setText("새벽 플레이리스트");
                        ((Button) pane.lookupButton(ButtonType.OK)).fire();
                    });
            waitFor(() ->
                    ((Label) stages[0].getScene().lookup("#selectedPlaylistTitle"))
                            .getText()
                            .equals("새벽 플레이리스트"));
            fx(() -> {
                playlistMenu(stages[0], "deletePlaylistButton").fire();
                return null;
            });
            waitFor(() ->
                    ((ListView<?>) stages[0].getScene().lookup("#collectionList"))
                            .getItems().stream()
                                    .noneMatch(p -> ((UserPlaylist) p).name().equals("새벽 플레이리스트")));
            fx(() -> {
                button(stages[0], "settingsPageButton").fire();
                button(stages[0], "startSleepButton").fire();
                button(stages[0], "cancelSleepButton").fire();
                capture(stages[0], "settings.png");
                return null;
            });
            assertEquals(
                    1, db.scalar("SELECT COUNT(*) FROM play_history WHERE playback_type='SHARED'"));
            assertTrue(
                    db.scalar("SELECT COUNT(*) FROM play_history WHERE playback_type='PERSONAL'")
                            >= 5);
            verifyGlass(apps[0], stages[0]);
            verifyHome(apps[0], stages[0], db, dir);
            TogetherViewChecks.verify(apps, stages, db);
            FavoriteViewChecks.verify(apps, stages, db, dir);
            SettingsViewChecks.verify(apps, stages, db, dir);
            LpViewChecks.verify();
            AuthViewChecks.verify(apps, stages);
        } catch (Exception | AssertionError failure) {
            fx(() -> {
                for (int i = 0; i < 2; i++)
                    if (apps[i] != null) {
                        System.out.println(
                                "UI_FAILURE client="
                                        + i
                                        + " personalSong="
                                        + value(apps[i], "personalSong")
                                        + " ready="
                                        + value(apps[i], "ready")
                                        + " mode="
                                        + value(apps[i], "personalMode")
                                        + " player="
                                        + (player(apps[i]) == null
                                                ? "none"
                                                : player(apps[i]).getStatus())
                                        + " status="
                                        + ((Label) value(apps[i], "fileStatus")).getText());
                        capture(stages[i], "lp-menu-failure-" + i + ".png");
                    }
                return null;
            });
            throw failure;
        } finally {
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

    @SuppressWarnings("unchecked")
    static void verifyGlass(SyncMusicApp app, Stage stage) throws Exception {
        var rows = fx(() -> List.copyOf(table(stage, "sharedPlaylist").getItems()));
        fx(() -> {
            var start =
                    SyncMusicApp.class.getDeclaredMethod("requestPersonal", Song.class, List.class);
            start.setAccessible(true);
            Song track =
                    rows.stream()
                            .map(PlaylistItem::song)
                            .filter(s -> s.durationMs() > 10000)
                            .findFirst()
                            .orElseThrow();
            start.invoke(app, track, List.of(track));
            return null;
        });
        waitFor(() -> playing(app));
        MediaPlayer media = fx(() -> player(app));
        var scene = stage.getScene();
        Object account = fx(() -> value(app, "account")), client = fx(() -> value(app, "client"));
        var home = fx(() -> (syncmusic.controller.HomeController) value(app, "homePage"));
        fx(() -> {
            button(stage, "settingsPageButton").fire();
            ((CheckBox) scene.lookup("#animationsEnabled")).setSelected(false);
            return null;
        });
        fx(() -> {
            stage.setWidth(1440);
            stage.setHeight(1000);
            return null;
        });
        waitFor(() -> stage.getScene().getWidth() >= 1438);
        for (var theme : syncmusic.ui.GlassTheme.values()) {
            fx(() -> {
                ((ComboBox<syncmusic.ui.GlassTheme>) scene.lookup("#themeSelector"))
                        .setValue(theme);
                button(stage, "homePageButton").fire();
                home.history(rows);
                home.rankings(
                        ChartPeriod.DAY,
                        ((TableView<RankingItem>) value(app, "rankingTable")).getItems());
                scene.getRoot().applyCss();
                scene.getRoot().layout();
                assertSame(media, player(app));
                assertSame(scene, stage.getScene());
                assertSame(account, value(app, "account"));
                assertSame(client, value(app, "client"));
                assertTrue(playing(app));
                assertNotEquals(
                        javafx.animation.Animation.Status.RUNNING, home.lp().rotationStatus());
                capture(stage, "glass-" + theme.name().toLowerCase(Locale.ROOT) + ".png");
                return null;
            });
        }
        fx(() -> {
            button(stage, "settingsPageButton").fire();
            ((ComboBox<syncmusic.ui.GlassTheme>) scene.lookup("#themeSelector"))
                    .setValue(syncmusic.ui.GlassTheme.MIDNIGHT);
            ((CheckBox) scene.lookup("#animationsEnabled")).setSelected(true);
            button(stage, "homePageButton").fire();
            return null;
        });
        waitFor(() -> home.lp().rotationStatus() == javafx.animation.Animation.Status.RUNNING);
        double angle = fx(() -> home.lp().angle());
        waitFor(() -> Math.abs(home.lp().angle() - angle) > 1);
        fx(() -> {
            button(stage, "personalPlayButton").fire();
            return null;
        });
        waitFor(() -> home.lp().rotationStatus() != javafx.animation.Animation.Status.RUNNING);
        fx(() -> {
            button(stage, "personalPlayButton").fire();
            button(stage, "settingsPageButton").fire();
            return null;
        });
        waitFor(() -> !home.isVisible());
        assertNotEquals(
                javafx.animation.Animation.Status.RUNNING, fx(() -> home.lp().rotationStatus()));
        fx(() -> {
            ((CheckBox) scene.lookup("#animationsEnabled")).setSelected(false);
            button(stage, "recentPageButton").fire();
            assertFalse(syncmusic.ui.AnimationPolicy.shown(home.lp()));
            button(stage, "playlistsPageButton").fire();
            assertTrue(((javafx.scene.Node) value(app, "myPage")).isVisible());
            button(stage, "homePageButton").fire();
            double before = ((Slider) scene.lookup("#volumeSlider")).getValue();
            button(stage, "muteButton").fire();
            assertEquals(0, media.getVolume());
            button(stage, "muteButton").fire();
            assertEquals(before, media.getVolume(), .001);
            stage.setWidth(1140);
            stage.setHeight(800);
            capture(stage, "glass-compact.png");
            button(stage, "settingsPageButton").fire();
            capture(stage, "glass-settings.png");
            ((CheckBox) scene.lookup("#animationsEnabled")).setSelected(true);
            var saved = (syncmusic.ui.AppearanceSettings) value(app, "appearance");
            assertEquals(syncmusic.ui.GlassTheme.MIDNIGHT, saved.theme);
            assertTrue(saved.animations);
            return null;
        });
    }

    @SuppressWarnings("unchecked")
    static void verifyHome(SyncMusicApp app, Stage stage, TestDatabase db, Path dir)
            throws Exception {
        long user = fx(() -> ((UserInfo) value(app, "account")).id());
        Song playable = fx(() -> ((Song) value(app, "personalSong")));
        for (int i = 0; i < 6; i++) {
            Song song = db.song(dir, 300 + i, 700);
            db.store.recordPersonal(user, song.id(), UUID.randomUUID().toString());
        }
        db.store.recordPersonal(user, playable.id(), UUID.randomUUID().toString());
        var home = fx(() -> (syncmusic.controller.HomeController) value(app, "homePage"));
        fx(() -> {
            stage.setWidth(1440);
            stage.setHeight(1000);
            ((CheckBox) stage.getScene().lookup("#animationsEnabled")).setSelected(false);
            button(stage, "homePageButton").fire();
            return null;
        });
        var expected = db.store.recent(user).stream().map(Song::id).toList();
        waitFor(() -> {
            var recent = (javafx.scene.layout.HBox) stage.getScene().lookup("#homeRecent");
            return recent.getChildren().stream().allMatch(n -> n.getUserData() instanceof Song)
                    && recent.getChildren().stream()
                            .map(n -> ((Song) n.getUserData()).id())
                            .toList()
                            .equals(expected);
        });
        assertEquals(6, expected.size());
        assertNull(fx(() -> stage.getScene().lookup("#homeRooms")));
        for (var period : ChartPeriod.values()) {
            var ranking = db.store.rankings(period);
            fx(() -> {
                ((ToggleButton) stage.getScene().lookup("#homeChart" + period.name())).fire();
                return null;
            });
            waitFor(() ->
                    ((javafx.scene.layout.GridPane) stage.getScene().lookup("#homeToday"))
                            .getChildren().stream()
                                    .map(n -> (RankingItem) n.getUserData())
                                    .toList()
                                    .equals(ranking));
        }
        fx(() -> {
            // A delayed DAY response must not overwrite ALL, even when its counts differ.
            var grid = (javafx.scene.layout.GridPane) stage.getScene().lookup("#homeToday");
            var before = List.copyOf(grid.getChildren());
            home.rankings(ChartPeriod.DAY, List.of());
            assertEquals(before, grid.getChildren());
            button(stage, "homeRecentAll").fire();
            assertFalse(((javafx.scene.Node) value(home, "hero")).isVisible());
            assertEquals(
                    6,
                    ((javafx.scene.layout.HBox) stage.getScene().lookup("#homeRecent"))
                            .getChildren()
                            .size());
            button(stage, "homePageButton").fire();
            button(stage, "returnSharedButton").fire();
            return null;
        });
        waitFor(() -> !Boolean.TRUE.equals(value(app, "personalMode")));
        waitFor(() -> home.lp().rotationStatus() != javafx.animation.Animation.Status.RUNNING);
        fx(() -> {
            var art = (syncmusic.controller.HomeArtwork) value(home, "artwork");
            var label = (javafx.scene.shape.Circle) value(home.lp(), "label");
            assertTrue(
                    ((syncmusic.ui.LpArtwork) value(home, "record")).hasCover(),
                    "Pausing personal playback must retain its circular album label");
            capture(stage, "home-v2-paused-label.png");
            button(stage, "homePageButton").fire();
            button(stage, "recentSong" + playable.id()).fire();
            ((CheckBox) stage.getScene().lookup("#animationsEnabled")).setSelected(true);
            return null;
        });
        waitFor(() ->
                playing(app)
                        && home.lp().rotationStatus() == javafx.animation.Animation.Status.RUNNING);
        fx(() -> {
            var art = (syncmusic.controller.HomeArtwork) value(home, "artwork");
            var image = new javafx.scene.image.WritableImage(60, 40);
            for (int y = 0; y < 40; y++)
                for (int x = 0; x < 60; x++)
                    image.getPixelWriter()
                            .setColor(x, y, javafx.scene.paint.Color.hsb(210 + x, .3, .8));
            art.remember(playable, image);
            var fill =
                    (javafx.scene.paint.ImagePattern)
                            ((javafx.scene.shape.Circle) value(home.lp(), "label")).getFill();
            assertEquals(40, fill.getImage().getWidth());
            assertEquals(40, fill.getImage().getHeight());
            var large =
                    syncmusic.controller.HomeArtwork.square(
                            new javafx.scene.image.WritableImage(800, 600));
            assertEquals(256, large.getWidth());
            assertEquals(256, large.getHeight());
            return null;
        });
        waitFor(() -> ((javafx.scene.Node) value(home.lp(), "oldLabel")).getOpacity() == 0);
        for (var theme : syncmusic.ui.GlassTheme.values())
            fx(() -> {
                ((ComboBox<syncmusic.ui.GlassTheme>) stage.getScene().lookup("#themeSelector"))
                        .setValue(theme);
                capture(stage, "home-v2-" + theme.name().toLowerCase(Locale.ROOT) + ".png");
                return null;
            });
        fx(() -> {
            ((ComboBox<syncmusic.ui.GlassTheme>) stage.getScene().lookup("#themeSelector"))
                    .setValue(syncmusic.ui.GlassTheme.MIDNIGHT);
            var central = (ScrollPane) stage.getScene().lookup("#homeScroll");
            central.setVvalue(1);
            capture(stage, "home-v2-chart.png");
            central.setVvalue(0);
            stage.setWidth(1140);
            stage.setHeight(800);
            return null;
        });
        waitFor(() ->
                Math.abs(stage.getScene().getWidth() - 1140) < 2
                        && Math.abs(stage.getScene().getHeight() - 800) < 2);
        fx(() -> {
            capture(stage, "home-v2-compact.png");
            var recent = (ScrollPane) stage.getScene().lookup("#homeRecentScroll");
            assertTrue(
                    recent.getContent().getLayoutBounds().getWidth()
                            > recent.getViewportBounds().getWidth());
            assertEquals(
                    1,
                    ((javafx.scene.layout.GridPane) stage.getScene().lookup("#homeToday"))
                            .getColumnConstraints()
                            .size());
            recent.setHvalue(1);
            capture(stage, "home-v2-scroll.png");
            var previousRoom = value(app, "roomId");
            button(stage, "homeTogetherButton").fire();
            assertEquals(previousRoom, value(app, "roomId"));
            return null;
        });
    }

    static Object value(Object object, String name) {
        try {
            var f = object.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(object);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    static MediaPlayer player(SyncMusicApp app) {
        return (MediaPlayer) value(app, "player");
    }

    static boolean playing(SyncMusicApp app) {
        return player(app) != null && player(app).getStatus() == MediaPlayer.Status.PLAYING;
    }

    static TextInputControl field(Stage stage, String id) {
        return (TextInputControl) stage.getScene().lookup("#" + id);
    }

    static Button button(Stage stage, String id) {
        return (Button) stage.getScene().lookup("#" + id);
    }

    static MenuItem playlistMenu(Stage stage, String id) {
        return ((MenuButton) stage.getScene().lookup("#playlistOptionsButton"))
                .getItems().stream()
                        .filter(item -> id.equals(item.getId()))
                        .findFirst()
                        .orElseThrow();
    }

    @SuppressWarnings("unchecked")
    static TableView<PlaylistItem> table(Stage stage, String id) {
        return (TableView<PlaylistItem>) stage.getScene().lookup("#" + id);
    }

    static void enter(TableView<?> table) {
        Event.fireEvent(
                table,
                new KeyEvent(
                        KeyEvent.KEY_PRESSED, "", "", KeyCode.ENTER, false, false, false, false));
    }

    static <T> T fx(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action);
        Platform.runLater(task);
        // A cold JavaFX/font/native startup and two initial scene captures can exceed 10s.
        return task.get(30, TimeUnit.SECONDS);
    }

    static void waitFor(BooleanSupplier check) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (System.nanoTime() < end) {
            if (fx(check::getAsBoolean)) return;
            Thread.sleep(50);
        }
        fail("UI condition timeout");
    }

    static void dialog(Stage owner, Runnable open, Consumer<DialogPane> action) throws Exception {
        fx(() -> {
            Platform.runLater(open);
            return null;
        });
        waitFor(() ->
                Window.getWindows().stream()
                        .anyMatch(w ->
                                w instanceof Stage s
                                        && s.getOwner() == owner
                                        && s.isShowing()
                                        && s.getOpacity() >= .999));
        fx(() -> {
            Stage dialog =
                    (Stage)
                            Window.getWindows().stream()
                                    .filter(w ->
                                            w instanceof Stage s
                                                    && s.getOwner() == owner
                                                    && s.isShowing())
                                    .findFirst()
                                    .orElseThrow();
            DialogPane pane = (DialogPane) dialog.getScene().lookup(".dialog-pane");
            capture(
                    dialog,
                    pane.getContent() instanceof TabPane
                            ? "queue-dialog.png"
                            : dialog.getTitle().contains("저장")
                                    ? "save-dialog.png"
                                    : "name-dialog.png");
            action.accept(pane);
            return null;
        });
        waitFor(() ->
                Window.getWindows().stream()
                        .noneMatch(w ->
                                w instanceof Stage s && s.getOwner() == owner && s.isShowing()));
    }

    static void capture(Stage stage, String name) throws Exception {
        stage.getScene().getRoot().applyCss();
        stage.getScene().getRoot().layout();
        var shot = stage.getScene().snapshot(null);
        BufferedImage out =
                new BufferedImage(
                        (int) shot.getWidth(), (int) shot.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < out.getHeight(); y++)
            for (int x = 0; x < out.getWidth(); x++)
                out.setRGB(x, y, shot.getPixelReader().getArgb(x, y));
        ImageIO.write(out, "png", Path.of("target", "desktop-smoke", name).toFile());
    }
}
