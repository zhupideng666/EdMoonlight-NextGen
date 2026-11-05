// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click;



import wtf.moonlight.util.misc.InstanceAccess;

public interface IComponent extends InstanceAccess {
   default void drawScreen(int mouseX, int mouseY) {
   }

   default void mouseClicked(int mouseX, int mouseY, int mouseButton) {
   }

   default void mouseReleased(int mouseX, int mouseY, int state) {
   }

   default void keyTyped(char typedChar, int keyCode) {
   }
}
