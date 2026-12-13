package syncmusic.ui;

import javafx.animation.FadeTransition;
import javafx.scene.Parent;
import javafx.scene.control.MenuButton;
import javafx.util.Duration;

import java.util.*;

/** Updates existing roots in place, including dialogs. No scene/player/controller replacement. */
public final class ThemeManager {
    private final Set<Parent> roots = Collections.newSetFromMap(new WeakHashMap<>());
    private GlassTheme theme;
    private String fontClass = "font-normal";

    public void textSize(String size) {
        fontClass =
                size.equals("작게") ? "font-small" : size.equals("크게") ? "font-large" : "font-normal";
        roots.forEach(this::apply);
    }

    private void apply(Parent root) {
        root.setStyle(theme.tokens());
        root.getProperties().put(GlassTheme.class, theme);
        root.lookupAll(".syncmusic-lp").forEach(n -> ((LpView) n).setTheme(theme));
        root.getStyleClass().removeAll("font-small", "font-large", "font-normal");
        root.getStyleClass().add(fontClass);
    }

    public final AnimationPolicy motion = new AnimationPolicy();

    public ThemeManager(GlassTheme theme, boolean animations) {
        this.theme = theme;
        motion.enabledProperty().set(animations);
    }

    public GlassTheme theme() {
        return theme;
    }

    /** Style the native popup without replacing its items or changing dismissal rules. */
    public void menu(MenuButton button) {
        if (button.getProperties().putIfAbsent("glassMenuInstalled", true) != null) return;
        button.addEventHandler(
                MenuButton.ON_SHOWN,
                e -> {
                    if (button.getItems().isEmpty()) return;
                    var popup = button.getItems().get(0).getParentPopup();
                    if (popup == null) return;
                    popup.setAutoFix(true);
                    popup.setAutoHide(true);
                    popup.setHideOnEscape(true);
                    Parent root = popup.getScene().getRoot();
                    attach(root);
                    if (!root.getStyleClass().contains("glass-menu")) {
                        root.getStyleClass().add("glass-menu");
                        root.addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED, key -> {
                            if (key.getCode() == javafx.scene.input.KeyCode.ESCAPE) {
                                button.hide();
                                key.consume();
                            }
                        });
                    }
                    var fade =
                            (FadeTransition)
                                    root.getProperties()
                                            .computeIfAbsent(
                                                    "menuFade",
                                                    k -> {
                                                        var animation =
                                                                new FadeTransition(
                                                                        Duration.millis(120), root);
                                                        animation.setFromValue(0);
                                                        animation.setToValue(1);
                                                        return animation;
                                                    });
                    fade.stop();
                    root.setOpacity(1);
                    AnimationPolicy.play(root, fade);
                });
        button.addEventHandler(
                MenuButton.ON_HIDDEN,
                e -> {
                    if (button.getItems().isEmpty()) return;
                    var popup = button.getItems().get(0).getParentPopup();
                    if (popup != null
                            && popup.getScene().getRoot().getProperties().get("menuFade")
                                    instanceof FadeTransition fade) {
                        fade.stop();
                        popup.getScene().getRoot().setOpacity(1);
                    }
                });
    }

    public void attach(Parent root) {
        roots.add(root);
        motion.attach(root);
        apply(root);
        String css = getClass().getResource("/syncmusic/midnight.css").toExternalForm();
        if (!root.getStylesheets().contains(css)) root.getStylesheets().add(css);
    }

    public void select(GlassTheme theme) {
        this.theme = theme;
        roots.forEach(this::apply);
    }
}
