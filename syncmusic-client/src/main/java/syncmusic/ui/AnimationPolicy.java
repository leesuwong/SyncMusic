package syncmusic.ui;

import javafx.animation.Animation;
import javafx.beans.property.*;
import javafx.event.ActionEvent;
import javafx.scene.*;

import java.util.*;

/** Per-window visual motion; never registers media playback, heartbeat or timeout timers. */
public final class AnimationPolicy {
    private final BooleanProperty enabled = new SimpleBooleanProperty(true);
    private final Map<Animation, Node> active = new WeakHashMap<>();
    private final Set<Animation> installed = Collections.newSetFromMap(new WeakHashMap<>());

    public AnimationPolicy() {
        enabled.addListener((o, a, b) -> {
            if (!b) finishAll();
        });
    }

    public BooleanProperty enabledProperty() {
        return enabled;
    }

    public void attach(Parent root) {
        root.getProperties().put(AnimationPolicy.class, this);
    }

    public static AnimationPolicy of(Node node) {
        for (Node n = node; n != null; n = n.getParent()) {
            Object policy = n.getProperties().get(AnimationPolicy.class);
            if (policy instanceof AnimationPolicy p) return p;
        }
        return null;
    }

    public static boolean shown(Node node) {
        for (Node n = node; n != null; n = n.getParent()) if (!n.isVisible()) return false;
        return node.getScene() != null
                && node.getScene().getWindow() != null
                && node.getScene().getWindow().isShowing();
    }

    public static boolean allowed(Node node) {
        var policy = of(node);
        return (policy == null || policy.enabled.get()) && shown(node);
    }

    public static void play(Node node, Animation animation) {
        var policy = of(node);
        if (!allowed(node)) {
            finish(animation);
            return;
        }
        if (policy != null) {
            policy.active.put(animation, node);
            if (policy.installed.add(animation)) {
                var done = animation.getOnFinished();
                animation.setOnFinished(e -> {
                    policy.active.remove(animation);
                    if (done != null) done.handle(e);
                });
            }
        }
        animation.play();
    }

    private static void finish(Animation animation) {
        if (animation.getCycleCount() == Animation.INDEFINITE) {
            animation.pause();
            return;
        }
        // Start once so JavaFX captures start values, then commit the final visual state.
        animation.play();
        animation.jumpTo(animation.getTotalDuration());
        animation.stop();
        if (animation.getOnFinished() != null) animation.getOnFinished().handle(new ActionEvent());
    }

    public void finishHidden() {
        for (var entry : new ArrayList<>(active.entrySet()))
            if (!shown(entry.getValue())) {
                active.remove(entry.getKey());
                if (entry.getKey().getStatus() != Animation.Status.STOPPED) finish(entry.getKey());
            }
    }

    public void finishAll() {
        var copy = new ArrayList<>(active.keySet());
        active.clear();
        copy.stream()
                .filter(a -> a.getStatus() != Animation.Status.STOPPED)
                .forEach(AnimationPolicy::finish);
    }
}
