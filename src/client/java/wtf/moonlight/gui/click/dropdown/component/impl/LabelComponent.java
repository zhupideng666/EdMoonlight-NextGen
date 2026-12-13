package wtf.moonlight.gui.click.dropdown.component.impl;

import wtf.moonlight.gui.click.Component;
import wtf.moonlight.gui.click.dropdown.DropdownFont;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.module.values.impl.LabelValue;

/** 说明文字 / 分组标题（不能交互）。说明文字过长时自动换行。 */
public class LabelComponent extends Component {
   private final LabelValue setting;

   public LabelComponent(LabelValue setting) {
      this.setting = setting;
      this.setHeight(DropdownStyle.SET_ROW_H);
   }

   private DropdownFont font() {
      return this.setting.isHeader() ? DropdownStyle.label() : DropdownStyle.small();
   }

  /** 按当前宽度切行（宽度在布局后才确定，所以每帧算）。 */
   private java.util.List<String> cachedLines;
   private float cachedMax = -1.0F;
   private String cachedText;

   private java.util.List<String> lines() {
      DropdownFont font = this.font();
      float max = Math.max(40.0F, this.getWidth() - DropdownStyle.SET_PAD * 2.0F);
  // getHeight() asks for the lines too: only re-wrap when the width or the text changed
      if (this.cachedLines != null && max == this.cachedMax && this.setting.getName().equals(this.cachedText)) {
         return this.cachedLines;
      }
      this.cachedMax = max;
      this.cachedText = this.setting.getName();
      this.cachedLines = this.wrap(font, max);
      return this.cachedLines;
   }

   private java.util.List<String> wrap(DropdownFont font, float max) {
      java.util.List<String> out = new java.util.ArrayList<>();
      StringBuilder line = new StringBuilder();
      for (String word : this.setting.getName().split(" ")) {
         String next = line.length() == 0 ? word : line + " " + word;
         if (line.length() > 0 && font.getStringWidth(next) > max) {
            out.add(line.toString());
            line = new StringBuilder(word);
         } else {
            line = new StringBuilder(next);
         }
      }

      out.add(line.toString());
      return out;
   }

   private static final float LINE_H = 10.0F;

  /** from the wrapped text, so the layout knows the height before the label is ever drawn (no scroll jump) */
   @Override
   public float getHeight() {
      return Math.max(DropdownStyle.SET_ROW_H, this.lines().size() * LINE_H + 5.0F);
   }

   @Override
   public void drawScreen(int mouseX, int mouseY) {
      DropdownFont font = this.font();
      java.util.List<String> lines = this.lines();
      float lineH = LINE_H;
      float y = this.getY() + 2.5F;
      int color = (this.setting.isHeader() ? DropdownStyle.TEXT : DropdownStyle.TEXT_FAINT).getRGB();
      for (String l : lines) {
         font.drawString(l, this.getX() + DropdownStyle.SET_PAD, DropdownStyle.textY(font, y + lineH / 2.0F), color);
         y += lineH;
      }
   }

   @Override
   public boolean isVisible() {
      return this.setting.canDisplay();
   }
}
