package wtf.moonlight.util.render.engine;

import net.minecraft.client.gui.GuiGraphics;
import org.jspecify.annotations.Nullable;

/**
 * The {@link GuiGraphics} the client draws into right now. 1.8 code drew through global GL state;
 * the hooks (HUD, screens) set the current graphics here so {@link Draw2D} and the font renderer
 * can keep a context-free API.
 */
public final class RenderContext {
    private static @Nullable GuiGraphics graphics;

    private RenderContext() {
    }

    public static @Nullable GuiGraphics graphics() {
        return graphics;
    }

    /** Sets the current graphics and returns the previous one, so callers can restore it. */
    public static @Nullable GuiGraphics push(@Nullable GuiGraphics g) {
        GuiGraphics previous = graphics;
        graphics = g;
        return previous;
    }

    public static void pop(@Nullable GuiGraphics previous) {
        graphics = previous;
    }
}
