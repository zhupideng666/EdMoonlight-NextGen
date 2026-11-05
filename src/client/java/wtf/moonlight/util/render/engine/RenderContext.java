package wtf.moonlight.util.render.engine;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jspecify.annotations.Nullable;

/**
 * The {@link GuiGraphicsExtractor} the client draws into right now. 1.8 code drew through global GL state;
 * the hooks (HUD, screens) set the current graphics here so {@link Draw2D} and the font renderer
 * can keep a context-free API.
 */
public final class RenderContext {
    private static @Nullable GuiGraphicsExtractor graphics;

    private RenderContext() {
    }

    public static @Nullable GuiGraphicsExtractor graphics() {
        return graphics;
    }

    /** Sets the current graphics and returns the previous one, so callers can restore it. */
    public static @Nullable GuiGraphicsExtractor push(@Nullable GuiGraphicsExtractor g) {
        GuiGraphicsExtractor previous = graphics;
        graphics = g;
        return previous;
    }

    public static void pop(@Nullable GuiGraphicsExtractor previous) {
        graphics = previous;
    }
}
