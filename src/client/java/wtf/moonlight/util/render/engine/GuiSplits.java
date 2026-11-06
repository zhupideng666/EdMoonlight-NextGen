package wtf.moonlight.util.render.engine;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Entry point for {@link GuiSplitState}. */
public final class GuiSplits {
    private GuiSplits() {
    }

    /** Starts a new stratum and runs {@code action} after everything submitted before it has been drawn. */
    public static void splitBeforeThisStratum(GuiGraphicsExtractor graphics, Runnable action) {
        ((GuiSplitState) graphics.guiRenderState).ed$splitBeforeThisStratum(action);
    }
}
