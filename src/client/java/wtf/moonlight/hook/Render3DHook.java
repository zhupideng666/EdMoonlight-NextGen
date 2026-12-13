package wtf.moonlight.hook;

import org.jspecify.annotations.Nullable;
import wtf.moonlight.events.render.Render3DEvent;

/** Holds the current frame's world matrices until translucent terrain is about to be drawn. */
public final class Render3DHook {
    private static @Nullable Render3DEvent pending;

    private Render3DHook() {
    }

    public static void prepare(Render3DEvent event) {
        pending = event;
    }

    public static void render() {
        Render3DEvent event = pending;
        pending = null;
        if (event != null) {
            Hooks.call(event);
        }
    }
}
