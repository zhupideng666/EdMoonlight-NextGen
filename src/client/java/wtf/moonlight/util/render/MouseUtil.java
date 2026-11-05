package wtf.moonlight.util.render;

public class MouseUtil {
   public static boolean isHovered2(float x, float y, float width, float height, int mouseX, int mouseY) {
      return mouseX >= x && mouseX <= x + width && mouseY >= y && mouseY <= y + height;
   }
}
