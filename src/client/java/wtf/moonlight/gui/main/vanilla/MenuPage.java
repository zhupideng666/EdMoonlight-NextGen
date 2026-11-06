package wtf.moonlight.gui.main.vanilla;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;

/**
 * A vanilla 1.21 screen drawn as a 1.8 EdMoonlight orbit page (out of world). The page draws everything after the
 * menu sky and receives all mouse input; keyboard input stays with the screen (the focused widget).
 */
public interface MenuPage {
   void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick);

   boolean mouseClicked(MouseButtonEvent event, boolean doubleClick);

   boolean mouseReleased(MouseButtonEvent event);

   boolean mouseDragged(MouseButtonEvent event, double dx, double dy);

   boolean mouseScrolled(double x, double y, double h, double v);
}
