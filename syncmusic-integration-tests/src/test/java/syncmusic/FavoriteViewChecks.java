package syncmusic;

import static org.junit.jupiter.api.Assertions.*;

import static syncmusic.DesktopSmokeTest.*;

import javafx.scene.control.*;
import javafx.stage.Stage;

import syncmusic.model.*;
import syncmusic.ui.*;

import java.nio.file.Path;
import java.util.*;

final class FavoriteViewChecks {
    static void verify(SyncMusicApp[] apps, Stage[] stages, TestDatabase db, Path dir)
            throws Exception {
        var app = apps[0];
        var stage = stages[0];
        var state = fx(() -> (FavoriteState) value(app, "favoriteState"));
        long user = fx(() -> ((UserInfo) value(app, "account")).id());
        Song song = fx(() -> (Song) value(app, "personalSong"));
        for (var row : db.store.favorites(user)) db.store.setFavorite(user, row.song().id(), false);
        fx(() -> {
            state.reload();
            button(stage, "favoritesNav").fire();
            return null;
        });
        waitFor(() -> state.items().isEmpty());
        long plays = db.scalar("SELECT COUNT(*) FROM play_history");
        fx(() -> {
            button(stage, "favoriteCurrentButton").fire();
            button(stage, "favoriteCurrentButton").fire();
            button(stage, "favoriteCurrentButton").fire();
            return null;
        });
        waitFor(() -> state.selected(song) && value(state, "request") == null);
        assertEquals(1, db.store.favorites(user).size());
        fx(() -> {
            assertEquals("좋아요 취소", button(stage, "favoriteCurrentButton").getAccessibleText());
            stage.getScene().getRoot().applyCss();
            stage.getScene().getRoot().layout();
            var more = (MenuButton) stage.getScene().lookup("#favoriteMore" + song.id());
            assertNotNull(more.getGraphic());
            assertEquals(2, more.getItems().size());
            var rowHeart = button(stage, "favoriteSong" + song.id());
            assertEquals("좋아요 취소", rowHeart.getAccessibleText());
            return null;
        });
        assertEquals(plays, db.scalar("SELECT COUNT(*) FROM play_history"));
        long other = fx(() -> ((UserInfo) value(apps[1], "account")).id());
        assertTrue(db.store.favorites(other).isEmpty());
        for (int i = 0; i < 5; i++)
            db.store.setFavorite(user, db.song(dir, 600 + i, 1500).id(), true);
        var online =
                db.store.importOnline(
                        new Song(
                                0,
                                "온라인 테스트 음악",
                                "테스트 아티스트",
                                "audius-test.mp3",
                                "c".repeat(64),
                                120000,
                                0,
                                "audio/mpeg",
                                "AUDIUS",
                                "TestStage4"));
        db.store.setFavorite(user, online.id(), true);
        fx(() -> {
            state.reload();
            return null;
        });
        waitFor(() -> state.items().size() == 7);
        fx(() -> {
            assertTrue(
                    state.selected(
                            new Song(
                                    0,
                                    online.title(),
                                    online.artist(),
                                    online.fileName(),
                                    online.fileHash(),
                                    online.durationMs(),
                                    0,
                                    online.mimeType(),
                                    "AUDIUS",
                                    online.externalId())));
            stage.setWidth(1440);
            stage.setHeight(1000);
            ((TextField) stage.getScene().lookup("#favoritesSearch")).setText("온라인");
            assertEquals(
                    1,
                    ((TableView<?>) stage.getScene().lookup("#favoritesTable")).getItems().size());
            ((TextField) stage.getScene().lookup("#favoritesSearch")).clear();
            ((ToggleButton) stage.getScene().lookup("#favoritesSort1")).fire();
            return null;
        });
        for (var theme : GlassTheme.values())
            fx(() -> {
                ((ComboBox<GlassTheme>) stage.getScene().lookup("#themeSelector")).setValue(theme);
                capture(stage, "favorites-" + theme.name().toLowerCase(Locale.ROOT) + ".png");
                return null;
            });
        fx(() -> {
            ((ComboBox<GlassTheme>) stage.getScene().lookup("#themeSelector"))
                    .setValue(GlassTheme.values()[0]);
            stage.setWidth(1060);
            stage.setHeight(760);
            return null;
        });
        waitFor(() -> stage.getScene().getWidth() <= 1062);
        fx(() -> {
            capture(stage, "favorites-compact.png");
            stage.setWidth(1440);
            stage.setHeight(1000);
            state.toggle(song);
            return null;
        });
        waitFor(() -> !state.selected(song) && value(state, "request") == null);
        assertEquals(6, db.store.favorites(user).size());
        fx(() -> {
            var sent = new ArrayList<Message>();
            var failed =
                    new FavoriteState(
                            m -> {
                                sent.add(m);
                                return true;
                            },
                            m -> {});
            failed.connected();
            failed.receive(Message.notice("FAVORITES", null, "[]"));
            failed.toggle(song);
            assertTrue(failed.selected(song));
            String id = sent.get(sent.size() - 1).requestId();
            failed.receive(Message.notice("ERROR", null, "테스트 오류").correlated(id));
            assertFalse(failed.selected(song));
            assertTrue(failed.items().isEmpty());
            failed.clear();
            // Play only a local fixture; online network availability is not assumed.
            ((TextField) stage.getScene().lookup("#favoritesSearch")).setText("600");
            button(stage, "favoritesPlayAll").fire();
            return null;
        });
        waitFor(() -> Boolean.TRUE.equals(value(app, "personalMode")));
        fx(() -> {
            ((TextField) stage.getScene().lookup("#favoritesSearch")).clear();
            capture(stage, "favorites-final.png");
            return null;
        });
    }
}
