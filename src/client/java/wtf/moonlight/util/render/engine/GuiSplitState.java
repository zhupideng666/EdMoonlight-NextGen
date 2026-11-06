package wtf.moonlight.util.render.engine;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;

/**
 * Client additions to 26.2 {@code GuiRenderState} (implemented by {@code mixin.render.GuiRenderStateMixin}):
 * extra split points where the GUI drawn so far is flushed to the main target and an action runs (blur / shadow
 * sources that must see the GUI below them, 1.8 drew immediately).
 */
public interface GuiSplitState {
    /** Runs {@code action} once everything before the current stratum has been drawn (call nextStratum first). */
    void ed$splitBeforeThisStratum(Runnable action);

    List<Integer> ed$splitStrata();

    List<Runnable> ed$splitActions();

    int ed$firstStratumAfterBlur();

    int ed$strataCount();

    /** Elements and glyphs of strata {@code [from, to)} in draw order. */
    void ed$forEachElement(Consumer<GuiElementRenderState> consumer, int from, int to);
}
