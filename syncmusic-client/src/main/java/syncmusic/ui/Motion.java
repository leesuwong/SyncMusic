package syncmusic.ui;

import javafx.animation.*;
import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.image.ImageView;
import javafx.scene.layout.Pane;
import javafx.stage.Stage;
import javafx.util.Duration;

import syncmusic.model.PlaylistItem;

import java.util.*;
import java.util.stream.Collectors;

/** 화면 효과만 담당합니다. 목록 데이터나 음악 제어 메시지를 지연시키지 않습니다. */
public final class Motion {
    private Motion() {}

    public static final Interpolator EASE = Interpolator.SPLINE(.22, .8, .22, 1);

    public static void button(ButtonBase button) {
        if (button.getProperties().putIfAbsent("motion-installed", true) != null) return;
        Runnable animate =
                () -> {
                    ScaleTransition animation =
                            (ScaleTransition) button.getProperties().get("button-motion");
                    if (animation != null) animation.stop();
                    if (!AnimationPolicy.allowed(button)) {
                        button.setScaleX(1);
                        button.setScaleY(1);
                        return;
                    }
                    double scale = button.isPressed() ? .96 : button.isHover() ? 1.025 : 1;
                    if (animation == null) {
                        animation = new ScaleTransition(Duration.millis(170), button);
                        animation.setInterpolator(EASE);
                    }
                    animation.setToX(scale);
                    animation.setToY(scale);
                    button.getProperties().put("button-motion", animation);
                    AnimationPolicy.play(button, animation);
                };
        button.hoverProperty().addListener((o, a, b) -> animate.run());
        button.pressedProperty().addListener((o, a, b) -> animate.run());
    }

    public static void reveal(Node node, double x, double y, int millis) {
        Animation old = (Animation) node.getProperties().get("reveal-motion");
        if (old != null) old.stop();
        if (!AnimationPolicy.allowed(node)) {
            node.setOpacity(1);
            node.setTranslateX(0);
            node.setTranslateY(0);
            return;
        }
        node.setOpacity(0);
        node.setTranslateX(x);
        node.setTranslateY(y);
        FadeTransition fade = new FadeTransition(Duration.millis(millis), node);
        fade.setToValue(1);
        fade.setInterpolator(EASE);
        TranslateTransition slide = new TranslateTransition(Duration.millis(millis), node);
        slide.setToX(0);
        slide.setToY(0);
        slide.setInterpolator(EASE);
        ParallelTransition animation = new ParallelTransition(fade, slide);
        node.getProperties().put("reveal-motion", animation);
        AnimationPolicy.play(node, animation);
    }

    public static void loading(Button button, boolean busy) {
        RotateTransition old = (RotateTransition) button.getProperties().remove("loading-motion");
        if (old != null) {
            old.stop();
            old.getNode().setRotate(0);
        }
        if (busy && AnimationPolicy.allowed(button)) {
            RotateTransition spin =
                    new RotateTransition(Duration.millis(1000), button.getGraphic());
            spin.setByAngle(360);
            spin.setInterpolator(Interpolator.LINEAR);
            spin.setCycleCount(Animation.INDEFINITE);
            AnimationPolicy.play(button, spin);
            button.getProperties().put("loading-motion", spin);
        }
    }

    public static void saved(ButtonBase button) {
        PauseTransition old = (PauseTransition) button.getProperties().remove("saved-motion");
        if (old != null) old.stop();
        if (!button.getStyleClass().contains("saved-feedback"))
            button.getStyleClass().add("saved-feedback");
        PauseTransition pause = new PauseTransition(Duration.millis(900));
        pause.setOnFinished(e -> button.getStyleClass().remove("saved-feedback"));
        button.getProperties().put("saved-motion", pause);
        AnimationPolicy.play(button, pause);
    }

    private static boolean shown(Node node) {
        for (Node n = node; n != null; n = n.getParent()) if (!n.isVisible()) return false;
        return AnimationPolicy.allowed(node);
    }

    public static void replaceItems(
            TableView<PlaylistItem> table, List<PlaylistItem> items, Pane effects) {
        if (table.getItems().equals(items)) return;
        Set<Long> before =
                table.getItems().stream().map(PlaylistItem::id).collect(Collectors.toSet());
        Set<Long> after = items.stream().map(PlaylistItem::id).collect(Collectors.toSet());
        boolean visible = effects != null && shown(table);
        if (visible)
            for (Node n : table.lookupAll(".table-row-cell")) {
                if (n instanceof TableRow<?> row
                        && row.getItem() instanceof PlaylistItem item
                        && !after.contains(item.id())) {
                    Bounds bounds = effects.sceneToLocal(row.localToScene(row.getBoundsInLocal()));
                    Bounds tableBounds =
                            effects.sceneToLocal(table.localToScene(table.getBoundsInLocal()));
                    if (bounds.getMinY() < tableBounds.getMinY() + 35
                            || bounds.getMaxY() > tableBounds.getMaxY()) continue;
                    ImageView ghost = new ImageView(row.snapshot(null, null));
                    ghost.setManaged(false);
                    ghost.relocate(bounds.getMinX(), bounds.getMinY());
                    effects.getChildren().add(ghost);
                    Timeline out =
                            new Timeline(
                                    new KeyFrame(
                                            Duration.millis(180),
                                            new KeyValue(ghost.opacityProperty(), 0, EASE),
                                            new KeyValue(ghost.translateXProperty(), -32, EASE)));
                    out.setOnFinished(e -> effects.getChildren().remove(ghost));
                    AnimationPolicy.play(ghost, out);
                }
            }
        // 먼저 최신 데이터를 적용합니다. 애니메이션 종료 콜백에서 오래된 목록을 덮어쓰지 않습니다.
        table.getItems().setAll(items);
        if (visible)
            Platform.runLater(() -> {
                if (!shown(table)) return;
                table.applyCss();
                table.layout();
                for (Node n : table.lookupAll(".table-row-cell"))
                    if (n instanceof TableRow<?> row
                            && row.getItem() instanceof PlaylistItem item
                            && !before.contains(item.id())) {
                        reveal(row, 18, 0, 200);
                        // TableView 가상 행이 스크롤로 재사용되면 효과를 즉시 정리합니다.
                        if (row.getProperties().putIfAbsent("motion-row-reset", true) == null)
                            row.itemProperty()
                                    .addListener((o, a, b) -> {
                                        Animation animation =
                                                (Animation)
                                                        row.getProperties().remove("reveal-motion");
                                        if (animation != null) animation.stop();
                                        row.setOpacity(1);
                                        row.setTranslateX(0);
                                        row.setTranslateY(0);
                                    });
                    }
            });
    }

    /** 재생목록은 소유 창 하단에서 올라오는 시트로 표시합니다. */
    public static void sheet(Dialog<?> dialog, Stage owner) {
        boolean[] closed = {false}, closing = {false};
        Timeline[] animation = {null};
        dialog.setOnShown(e -> {
            Stage stage = (Stage) dialog.getDialogPane().getScene().getWindow();
            double target =
                    Math.max(
                            owner.getY() + 45,
                            owner.getY() + owner.getHeight() - stage.getHeight() - 125);
            stage.setX(owner.getX() + (owner.getWidth() - stage.getWidth()) / 2);
            if (!AnimationPolicy.allowed(dialog.getDialogPane())) {
                stage.setY(target);
                stage.setOpacity(1);
                return;
            }
            stage.setY(target + 140);
            stage.setOpacity(0);
            javafx.beans.property.DoubleProperty y =
                    new javafx.beans.property.SimpleDoubleProperty(stage.getY());
            y.addListener((o, a, b) -> stage.setY(b.doubleValue()));
            animation[0] =
                    new Timeline(
                            new KeyFrame(
                                    Duration.millis(360),
                                    new KeyValue(y, target, EASE),
                                    new KeyValue(stage.opacityProperty(), 1, EASE)));
            AnimationPolicy.play(dialog.getDialogPane(), animation[0]);
        });
        dialog.setOnCloseRequest(e -> {
            if (closed[0] || !owner.isShowing() || !AnimationPolicy.allowed(dialog.getDialogPane()))
                return;
            e.consume();
            if (closing[0]) return;
            closing[0] = true;
            if (animation[0] != null) animation[0].stop();
            Stage stage = (Stage) dialog.getDialogPane().getScene().getWindow();
            javafx.beans.property.DoubleProperty y =
                    new javafx.beans.property.SimpleDoubleProperty(stage.getY());
            y.addListener((o, a, b) -> stage.setY(b.doubleValue()));
            animation[0] =
                    new Timeline(
                            new KeyFrame(
                                    Duration.millis(240),
                                    new KeyValue(y, stage.getY() + 100, EASE),
                                    new KeyValue(stage.opacityProperty(), 0, EASE)));
            animation[0].setOnFinished(done -> {
                closed[0] = true;
                dialog.close();
            });
            AnimationPolicy.play(dialog.getDialogPane(), animation[0]);
        });
        dialog.setOnHidden(e -> {
            if (animation[0] != null) animation[0].stop();
        });
    }
}
