// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown.component.impl;



import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.gui.click.dropdown.DropdownFont;

/** Mode / MultiBoolean 共用的芯片排布：标题一行，选项按宽度自动换行；绘制与点击使用同一套布局。 */
final class Chips {
   static final float LABEL_H = 14.0F;
   static final float H = 12.0F;
   static final float PAD_X = 5.0F;
   static final float GAP = 3.0F;
   static final float BOTTOM = 3.0F;

   private Chips() {
   }

   static DropdownFont font() {
      return DropdownStyle.small();
   }

   /** 每个元素为 {x, y, w, h}。 */
   static List<float[]> layout(List<String> items, float x, float y, float width) {
      DropdownFont font = font();
      float left = x + DropdownStyle.SET_PAD;
      float right = x + width - DropdownStyle.SET_PAD;
      float cx = left;
      float cy = y + LABEL_H;
      List<float[]> rects = new ArrayList<>(items.size());

      for (String item : items) {
         float w = Math.min(font.getStringWidth(item) + PAD_X * 2.0F, right - left);
         if (cx > left && cx + w > right) {
            cx = left;
            cy += H + GAP;
         }

         rects.add(new float[]{cx, cy, w, H});
         cx += w + GAP;
      }

      return rects;
   }

   static float height(List<float[]> rects, float y) {
      if (rects.isEmpty()) {
         return LABEL_H + BOTTOM;
      }

      float[] last = rects.get(rects.size() - 1);
      return last[1] + last[3] - y + BOTTOM;
   }

   static void drawLabel(String name, float x, float y, float width) {
      DropdownFont font = DropdownStyle.label();
      font.drawString(
         DropdownStyle.trim(font, name, width - DropdownStyle.SET_PAD * 2.0F),
         x + DropdownStyle.SET_PAD,
         DropdownStyle.textY(font, y + LABEL_H / 2.0F + 0.5F),
         DropdownStyle.TEXT_DIM.getRGB()
      );
   }

   static void drawChip(String text, float[] r, float selected, boolean hover) {
      Color idle = DropdownStyle.white(hover ? 30 : 16);
      Color active = DropdownStyle.accent();
      DropdownStyle.round(r[0], r[1], r[2], r[3], r[3] / 2.0F, DropdownStyle.lerp(idle, active, selected));
      DropdownFont font = font();
      String shown = DropdownStyle.trim(font, text, r[2] - PAD_X * 2.0F + 1.0F);
      Color idleText = hover ? DropdownStyle.TEXT : DropdownStyle.TEXT_DIM;
      Color textColor = DropdownStyle.lerp(idleText, DropdownStyle.onAccent(), selected);
      font.drawString(
         shown, r[0] + (r[2] - font.getStringWidth(shown)) / 2.0F, DropdownStyle.textY(font, r[1] + r[3] / 2.0F), textColor.getRGB()
      );
   }

   static boolean inside(float[] r, int mouseX, int mouseY) {
      return mouseX >= r[0] && mouseX <= r[0] + r[2] && mouseY >= r[1] && mouseY <= r[1] + r[3];
   }
}
