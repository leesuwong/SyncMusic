package syncmusic;

import static org.junit.jupiter.api.Assertions.*;

import static syncmusic.DesktopSmokeTest.*;

import javafx.animation.Animation;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.media.MediaPlayer;
import javafx.stage.Stage;

import syncmusic.controller.RoomControlsController;
import syncmusic.model.*;
import syncmusic.ui.GlassTheme;

import java.util.*;

/** Runs inside the existing two-window test, using the same real server and MySQL fixtures. */
final class TogetherViewChecks {
    @SuppressWarnings("unchecked")
    static void verify(SyncMusicApp[] apps, Stage[] stages, TestDatabase db) throws Exception {
        var app = apps[0];
        var stage = stages[0];
        var controls = fx(() -> (RoomControlsController) value(app, "roomControls"));
        fx(() -> {
            stage.setWidth(1440);
            stage.setHeight(1000);
            stage.setX(10);
            stage.setY(10);
            button(stage, "roomsPageButton").fire();
            button(stages[1], "roomsPageButton").fire();
            table(stage, "sharedPlaylist").getSelectionModel().selectFirst();
            enter(table(stage, "sharedPlaylist"));
            return null;
        });
        waitFor(() ->
                playing(apps[0])
                        && playing(apps[1])
                        && !Boolean.TRUE.equals(value(app, "personalMode")));
        waitFor(() ->
                stage.getScene().getWidth() > 1438
                        && controls.lp().rotationStatus() == Animation.Status.RUNNING);
        fx(() -> {
            assertFalse(stage.getScene().lookup("#roomPanel").isVisible());
            assertTrue(stage.getScene().lookup("#roomInside").isVisible());
            assertEquals(
                    2, ((ListView<?>) stage.getScene().lookup("#roomMembers")).getItems().size());
            assertEquals(76, table(stage, "sharedPlaylist").getFixedCellSize());
            assertEquals(76, table(stage, "personalPlaylist").getFixedCellSize());
            var names = (Map<Long, String>) value(app, "sharedContributors");
            for (var row : table(stage, "sharedPlaylist").getItems())
                assertEquals("나", names.get(row.id()));
            assertTrue(button(stages[1], "serverPlayButton").isDisabled());
            assertTrue(button(stages[1], "sharedRemoveButton").isDisabled());
            assertTrue(
                    ((MenuButton) stages[1].getScene().lookup("#roomSettingsButton")).isDisabled());
            field(stage, "chatField").setText("지금 이 곡 같이 들어요 🎵");
            button(stage, "sendChatButton").fire();
            return null;
        });
        waitFor(() -> field(stage, "chatField").getText().isEmpty());
        fx(() -> {
            field(stages[1], "chatField").setText("좋아요! 함께 듣는 밤 🌙");
            button(stages[1], "sendChatButton").fire();
            return null;
        });
        waitFor(() ->
                ((syncmusic.ui.ChatView) value(app, "messages")).getText().contains("함께 듣는 밤 🌙"));
        fx(() -> {
            ((syncmusic.ui.ChatView) value(app, "messages")).latest();
            capture(stage, "together-v3-midnight.png");
            return null;
        });

        PlaylistMenuChecks.verify(app, stage);

        long first = fx(() -> table(stage, "sharedPlaylist").getItems().get(0).id());
        if (Boolean.getBoolean("syncmusic.togetherManualDrag")) {
            fx(() -> {
                stage.setTitle("SyncMusic QA - Together Drag");
                stage.toFront();
                stage.requestFocus();
                button(stage, "serverPlayButton").fire();
                return null;
            });
            System.out.println("TOGETHER_DRAG_READY: drag first shared row onto second row");
            long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(120);
            while (System.nanoTime() < deadline
                    && !fx(() -> table(stage, "sharedPlaylist").getItems().get(1).id() == first))
                Thread.sleep(100);
        } else {
            fx(() -> {
                ((MusicClient) value(app, "client"))
                        .send(
                                Message.reorder(
                                                first,
                                                table(stage, "sharedPlaylist")
                                                        .getItems()
                                                        .get(1)
                                                        .id())
                                        .inRoom((String) value(app, "roomId")));
                return null;
            });
        }
        waitFor(() ->
                table(stage, "sharedPlaylist").getItems().get(1).id() == first
                        && table(stages[1], "sharedPlaylist").getItems().get(1).id() == first);
        fx(() -> {
            table(stage, "sharedPlaylist").getSelectionModel().selectFirst();
            enter(table(stage, "sharedPlaylist"));
            return null;
        });
        waitFor(() ->
                playing(app)
                        && playing(apps[1])
                        && ((Message) value(app, "state"))
                                .track()
                                .equals(
                                        table(stage, "sharedPlaylist")
                                                .getItems()
                                                .get(0)
                                                .song()
                                                .fileHash())
                        && !((Message) value(app, "state")).preparing());

        var oldShared = fx(() -> player(app));
        var queue =
                fx(() -> {
                    var tracks =
                            new ArrayList<>(
                                    table(stage, "sharedPlaylist").getItems().stream()
                                            .map(PlaylistItem::song)
                                            .toList());
                    Collections.reverse(tracks);
                    return List.copyOf(tracks);
                });
        long revision = fx(() -> ((Message) value(apps[1], "state")).revision());
        RoomInfo originalRoom = fx(() -> (RoomInfo) value(app, "currentRoom"));
        fx(() -> {
            var method =
                    SyncMusicApp.class.getDeclaredMethod("requestPersonal", Song.class, List.class);
            method.setAccessible(true);
            method.invoke(app, queue.get(0), queue);
            return null;
        });
        waitFor(() -> playing(app) && Boolean.TRUE.equals(value(app, "personalMode")));
        fx(() -> {
            assertEquals(MediaPlayer.Status.DISPOSED, oldShared.getStatus());
            assertTrue(playing(apps[1]));
            assertEquals(Animation.Status.RUNNING, controls.lp().rotationStatus());
            button(stage, "nextButton").fire();
            return null;
        });
        waitFor(() ->
                playing(app) && ((Song) value(app, "personalSong")).id() == queue.get(1).id());
        fx(() -> {
            button(stage, "previousButton").fire();
            return null;
        });
        waitFor(() ->
                playing(app) && ((Song) value(app, "personalSong")).id() == queue.get(0).id());
        fx(() -> {
            button(stage, "personalShuffleButton").fire();
            button(stage, "personalRepeatButton").fire();
            button(stage, "personalPlayButton").fire();
            var seek = (Slider) value(app, "seek");
            seek.setValue(7000);
            javafx.event.Event.fireEvent(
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
        waitFor(() ->
                player(app).getStatus() == MediaPlayer.Status.PAUSED
                        && player(app).getCurrentTime().toMillis() > 6500);
        long count = db.scalar("SELECT COUNT(*) FROM play_history WHERE playback_type='PERSONAL'");
        String title = fx(() -> ((Song) value(app, "personalSong")).title());
        var oldPersonal = fx(() -> player(app));
        fx(() -> {
            button(stage, "returnSharedButton").fire();
            return null;
        });
        waitFor(() -> playing(app) && !Boolean.TRUE.equals(value(app, "personalMode")));
        fx(() -> {
            assertEquals(MediaPlayer.Status.DISPOSED, oldPersonal.getStatus());
            assertEquals(title, ((Label) stage.getScene().lookup("#currentSong")).getText());
            assertEquals(7000, ((Slider) value(app, "seek")).getValue(), 500);
            button(stage, "personalPlayButton").fire();
            return null;
        });
        waitFor(() -> playing(app) && Boolean.TRUE.equals(value(app, "personalMode")));
        fx(() -> {
            assertTrue(player(app).getCurrentTime().toMillis() >= 6500);
            assertEquals(revision, ((Message) value(apps[1], "state")).revision());
            button(stage, "personalPlayButton").fire();
            return null;
        });
        assertEquals(
                count,
                db.scalar("SELECT COUNT(*) FROM play_history WHERE playback_type='PERSONAL'"));
        fx(() -> {
            var room = (RoomInfo) value(app, "currentRoom");
            assertEquals(originalRoom.shuffle(), room.shuffle());
            assertEquals(originalRoom.repeatMode(), room.repeatMode());
            return null;
        });
        dialog(
                stage,
                () -> button(stage, "openQueueButton").fire(),
                pane -> {
                    assertEquals(
                            1,
                            ((TabPane) pane.getContent()).getSelectionModel().getSelectedIndex());
                    ((Button) pane.lookup("#dialogCloseButton")).fire();
                });

        // Room policy only changes shared state, and a guest receives/loses permission live.
        fx(() -> {
            var all = (CheckMenuItem) controls.settings().getItems().get(0);
            all.setSelected(true);
            all.fire();
            return null;
        });
        waitFor(() -> !button(stages[1], "serverPlayButton").isDisabled());
        fx(() -> {
            button(stages[1], "serverPlayButton").fire();
            return null;
        });
        waitFor(() ->
                !((Message) value(app, "state")).playing()
                        && controls.lp().rotationStatus() != Animation.Status.RUNNING);
        fx(() -> {
            assertTrue(Boolean.TRUE.equals(value(app, "personalMode")));
            assertEquals(MediaPlayer.Status.PAUSED, player(app).getStatus());
            var all = (CheckMenuItem) controls.settings().getItems().get(0);
            all.setSelected(false);
            all.fire();
            return null;
        });
        waitFor(() -> button(stages[1], "serverPlayButton").isDisabled());
        var privateShuffle =
                fx(() ->
                        ((syncmusic.playback.PlaybackQueue) value(app, "personalPolicy"))
                                .shuffle());
        var privateRepeat =
                fx(() ->
                        ((syncmusic.playback.PlaybackQueue) value(app, "personalPolicy")).repeat());
        fx(() -> {
            button(stage, "roomShuffleButton").fire();
            return null;
        });
        waitFor(() -> ((RoomInfo) value(app, "currentRoom")).shuffle() != originalRoom.shuffle());
        fx(() -> {
            button(stage, "roomRepeatButton").fire();
            return null;
        });
        waitFor(() ->
                !((RoomInfo) value(app, "currentRoom"))
                        .repeatMode()
                        .equals(originalRoom.repeatMode()));
        fx(() -> {
            var policy = (syncmusic.playback.PlaybackQueue) value(app, "personalPolicy");
            assertEquals(privateShuffle, policy.shuffle());
            assertEquals(privateRepeat, policy.repeat());
            return null;
        });
        fx(() -> {
            button(stage, "serverPlayButton").fire();
            return null;
        });
        waitFor(() -> playing(app) && !Boolean.TRUE.equals(value(app, "personalMode")));
        for (var theme : GlassTheme.values())
            fx(() -> {
                ((ComboBox<GlassTheme>) stage.getScene().lookup("#themeSelector")).setValue(theme);
                capture(stage, "together-v3-" + theme.name().toLowerCase(Locale.ROOT) + ".png");
                return null;
            });

        String longText =
                "긴 한글 메시지 🎵\n"
                        + "줄바꿈없는한글".repeat(35)
                        + "\n"
                        + "LongEnglishWord".repeat(15)
                        + "\nhttps://example.com/"
                        + "path".repeat(30)
                        + "\n마지막 줄 🌙";
        fx(() -> {
            ((ComboBox<GlassTheme>) stage.getScene().lookup("#themeSelector"))
                    .setValue(GlassTheme.MIDNIGHT);
            field(stage, "chatField").setText(longText);
            button(stage, "sendChatButton").fire();
            return null;
        });
        waitFor(() ->
                ((syncmusic.ui.ChatView) value(apps[1], "messages")).getText().contains(longText));
        fx(() -> {
            ((syncmusic.ui.ChatView) value(app, "messages")).latest();
            return null;
        });
        waitFor(() ->
                stage.getScene().lookup("#chatMessages").lookupAll(".chat-body").stream()
                        .anyMatch(
                                n -> n instanceof Label label && label.getText().equals(longText)));
        fx(() -> {
            stage.getScene().getRoot().applyCss();
            stage.getScene().getRoot().layout();
            var chat = (ListView<?>) stage.getScene().lookup("#chatMessages");
            int checked = 0;
            for (Node n : chat.lookupAll(".chat-body"))
                if (n instanceof Label body && body.getText().equals(longText)) {
                    checked++;
                    assertTrue(
                            body.getHeight() >= body.prefHeight(body.getWidth()) - 1,
                            "Full wrapped body height");
                    assertTrue(body.isWrapText());
                }
            assertTrue(checked > 0);
            ((syncmusic.ui.ChatView) value(app, "messages")).latest();
            capture(stage, "together-v3-chat-long.png");
            button(stage, "myPageButton").fire();
            return null;
        });
        waitFor(() -> ((Node) value(app, "myPage")).getOpacity() == 1);
        fx(() -> {
            capture(stage, "together-v3-personal-list.png");
            button(stage, "roomsPageButton").fire();
            stage.setWidth(1140);
            stage.setHeight(800);
            return null;
        });
        waitFor(() ->
                Math.abs(stage.getScene().getWidth() - 1140) < 2
                        && Math.abs(stage.getScene().getHeight() - 800) < 2);
        waitFor(() ->
                ((Node) value(app, "roomPage")).getOpacity() == 1
                        && !((Node) value(app, "myPage")).isVisible());
        fx(() -> {
            capture(stage, "together-v3-compact.png");
            var entry = stage.getScene().lookup("#chatEntry");
            var panel = stage.getScene().lookup("#chatPane");
            assertTrue(
                    entry.localToScene(entry.getBoundsInLocal()).getMaxY()
                            <= panel.localToScene(panel.getBoundsInLocal()).getMaxY());
            button(stage, "leaveRoomButton").fire();
            return null;
        });
        waitFor(() ->
                value(app, "roomId") == null && stage.getScene().lookup("#roomPanel").isVisible());
        fx(() -> {
            capture(stage, "together-v3-lobby.png");
            return null;
        });
    }
}
