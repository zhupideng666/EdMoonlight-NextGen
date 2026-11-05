package wtf.moonlight.events.render;

import com.cubk.impl.Event;
import net.minecraft.client.gui.GuiGraphics;
import wtf.moonlight.util.render.ScaledResolution;

/** Fired once per frame after the vanilla HUD, in GUI coordinates. */
public record Render2DEvent(GuiGraphics graphics, float partialTicks, ScaledResolution scaledResolution) implements Event {
}
