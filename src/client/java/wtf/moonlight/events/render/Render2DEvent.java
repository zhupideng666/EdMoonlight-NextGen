package wtf.moonlight.events.render;

import com.cubk.impl.Event;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import wtf.moonlight.util.render.ScaledResolution;

/** Fired once per frame after the vanilla HUD, in GUI coordinates. */
public record Render2DEvent(GuiGraphicsExtractor graphics, float partialTicks, ScaledResolution scaledResolution) implements Event {
}
