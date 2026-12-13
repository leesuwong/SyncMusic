package syncmusic.ui;

import javafx.scene.*;
import javafx.scene.control.ButtonBase;
import javafx.scene.input.MouseEvent;
import javafx.stage.Stage;

/** Native JavaFX window controls, title dragging and edge resizing for the glass shell. */
public final class WindowChrome {
    private WindowChrome() {}

    public static void install(Stage stage, Node title, Scene scene) {
        double[] drag = new double[6];
        int[] edge = {0};
        title.setOnMousePressed(e -> {
            if (control(e.getTarget())) return;
            drag[0] = e.getScreenX() - stage.getX();
            drag[1] = e.getScreenY() - stage.getY();
        });
        title.setOnMouseDragged(e -> {
            if (control(e.getTarget()) || stage.isMaximized() || edge[0] != 0) return;
            stage.setX(e.getScreenX() - drag[0]);
            stage.setY(e.getScreenY() - drag[1]);
        });
        title.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2 && !control(e.getTarget()))
                stage.setMaximized(!stage.isMaximized());
        });
        scene.addEventFilter(
                MouseEvent.MOUSE_MOVED,
                e -> {
                    if (stage.isMaximized()) {
                        scene.setCursor(Cursor.DEFAULT);
                        return;
                    }
                    int hit =
                            hit(e.getSceneX(), e.getSceneY(), scene.getWidth(), scene.getHeight());
                    scene.setCursor(
                            switch (hit) {
                                case 1, 2 -> Cursor.H_RESIZE;
                                case 4, 8 -> Cursor.V_RESIZE;
                                case 5, 10 -> Cursor.NW_RESIZE;
                                case 6, 9 -> Cursor.NE_RESIZE;
                                default -> Cursor.DEFAULT;
                            });
                });
        scene.addEventFilter(
                MouseEvent.MOUSE_PRESSED,
                e -> {
                    edge[0] =
                            stage.isMaximized()
                                    ? 0
                                    : hit(
                                            e.getSceneX(),
                                            e.getSceneY(),
                                            scene.getWidth(),
                                            scene.getHeight());
                    if (edge[0] != 0) {
                        drag[0] = e.getScreenX();
                        drag[1] = e.getScreenY();
                        drag[2] = stage.getX();
                        drag[3] = stage.getY();
                        drag[4] = stage.getWidth();
                        drag[5] = stage.getHeight();
                        e.consume();
                    }
                });
        scene.addEventFilter(
                MouseEvent.MOUSE_DRAGGED,
                e -> {
                    if (edge[0] == 0) return;
                    double dx = e.getScreenX() - drag[0], dy = e.getScreenY() - drag[1];
                    boolean left = (edge[0] & 1) != 0, top = (edge[0] & 4) != 0;
                    if ((edge[0] & 3) != 0) {
                        double width = Math.max(stage.getMinWidth(), drag[4] + (left ? -dx : dx));
                        stage.setWidth(width);
                        if (left) stage.setX(drag[2] + drag[4] - width);
                    }
                    if ((edge[0] & 12) != 0) {
                        double height = Math.max(stage.getMinHeight(), drag[5] + (top ? -dy : dy));
                        stage.setHeight(height);
                        if (top) stage.setY(drag[3] + drag[5] - height);
                    }
                    e.consume();
                });
        scene.addEventFilter(MouseEvent.MOUSE_RELEASED, e -> edge[0] = 0);
    }

    private static int hit(double x, double y, double w, double h) {
        return (x < 7 ? 1 : x > w - 7 ? 2 : 0) | (y < 7 ? 4 : y > h - 7 ? 8 : 0);
    }

    private static boolean control(Object target) {
        for (Node n = target instanceof Node node ? node : null; n != null; n = n.getParent())
            if (n instanceof ButtonBase) return true;
        return false;
    }
}
