package wtf.moonlight.gui.click.dropdown.component.impl;

import java.awt.Color;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.gui.click.Component;
import wtf.moonlight.gui.click.dropdown.DropdownFont;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.module.values.impl.KeyValue;
import wtf.moonlight.util.render.MouseUtil;

/** 按键设置：左侧名称，右侧键名胶囊；点胶囊后按一个键，Esc / Backspace 清除。 */
public class KeyComponent extends Component {
   private final KeyValue setting;
   private boolean listening;

   public KeyComponent(KeyValue setting) {
      this.setting = setting;
      this.setHeight(DropdownStyle.SET_ROW_H);
   }

   public boolean isListening() {
      return this.listening;
   }

   public void blur() {
      this.listening = false;
   }

   private String label() {
      if (this.listening) {
         return "Press a key";
      }

      int k = this.setting.get();
      return k <= 0 ? "None" : Keyboard.getKeyName(k);
   }

   private float chipW(DropdownFont font) {
      return font.getStringWidth(this.label()) + 10.0F;
   }

   @Override
   public void drawScreen(int mouseX, int mouseY) {
      DropdownFont font = DropdownStyle.label();
      DropdownFont small = DropdownStyle.small();
      float cy = this.getY() + this.getHeight() / 2.0F;
      float w = this.chipW(small);
      float chipX = this.getX() + this.getWidth() - DropdownStyle.SET_PAD - w;
      boolean hover = DropdownStyle.hovered(chipX, cy - 6.0F, w, 12.0F, mouseX, mouseY);
      String name = DropdownStyle.trim(font, this.setting.getName(), chipX - this.getX() - DropdownStyle.SET_PAD - 4.0F);
      font.drawString(name, this.getX() + DropdownStyle.SET_PAD, DropdownStyle.textY(font, cy), DropdownStyle.TEXT_DIM.getRGB());
      Color bg = this.listening ? DropdownStyle.accent() : DropdownStyle.white(hover ? 30 : 18);
      DropdownStyle.round(chipX, cy - 6.0F, w, 12.0F, 4.0F, bg);
      small.drawString(this.label(), chipX + 5.0F, DropdownStyle.textY(small, cy), (this.listening ? DropdownStyle.onAccent() : DropdownStyle.TEXT).getRGB());
   }

   @Override
   public void mouseClicked(int mouseX, int mouseY, int mouseButton) {
      float w = this.chipW(DropdownStyle.small());
      float chipX = this.getX() + this.getWidth() - DropdownStyle.SET_PAD - w;
      float cy = this.getY() + this.getHeight() / 2.0F;
      if (mouseButton == 0 && MouseUtil.isHovered2(chipX, cy - 6.0F, w, 12.0F, mouseX, mouseY)) {
         this.listening = !this.listening;
      } else {
         this.listening = false;
      }
   }

   @Override
   public void keyTyped(char typedChar, int keyCode) {
      if (!this.listening) {
         return;
      }

      this.setting.set(keyCode == Keyboard.KEY_ESCAPE || keyCode == Keyboard.KEY_BACK ? 0 : keyCode);
      this.listening = false;
   }

   @Override
   public boolean isVisible() {
      return this.setting.canDisplay();
   }
}
