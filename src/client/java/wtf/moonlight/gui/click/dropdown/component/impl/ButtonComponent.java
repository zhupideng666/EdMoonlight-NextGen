package wtf.moonlight.gui.click.dropdown.component.impl;

import java.awt.Color;
import wtf.moonlight.gui.click.Component;
import wtf.moonlight.gui.click.dropdown.DropdownFont;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.module.values.impl.ButtonValue;
import wtf.moonlight.util.render.MouseUtil;

/** Action row: caption on the left, an accent pill button on the right; only the pill is clickable. */
public class ButtonComponent extends Component {
   private static final float BUTTON_H = 11.0F;
   private static final float BUTTON_PAD = 7.0F;
   private static final float MAX_BUTTON_W = 110.0F;
   private final ButtonValue setting;
   private long pressedAt;

   public ButtonComponent(ButtonValue setting) {
      this.setting = setting;
      this.setHeight(DropdownStyle.SET_ROW_H);
   }

   private float buttonWidth(DropdownFont font) {
      return Math.min(this.maxButtonWidth(), font.getStringWidth(this.setting.getName()) + BUTTON_PAD * 2.0F);
   }

  /** a long name must not push the pill past the row's left edge */
   private float maxButtonWidth() {
      return Math.max(30.0F, Math.min(MAX_BUTTON_W, this.getWidth() * 0.6F));
   }

   private float buttonX(DropdownFont font) {
      return this.getX() + this.getWidth() - DropdownStyle.SET_PAD - this.buttonWidth(font);
   }

   private float buttonY() {
      return this.getY() + (this.getHeight() - BUTTON_H) / 2.0F;
   }

   @Override
   public void drawScreen(int mouseX, int mouseY) {
      DropdownFont font = DropdownStyle.small();
      DropdownFont label = DropdownStyle.label();
      float centerY = this.getY() + this.getHeight() / 2.0F;
      float bx = this.buttonX(font);
      float bw = this.buttonWidth(font);
      float by = this.buttonY();
      String caption = DropdownStyle.trim(label, this.setting.getCaption(), bx - this.getX() - DropdownStyle.SET_PAD - 4.0F);
      label.drawString(caption, this.getX() + DropdownStyle.SET_PAD, DropdownStyle.textY(label, centerY), DropdownStyle.TEXT_DIM.getRGB());
      boolean hover = DropdownStyle.hovered(bx, by, bw, BUTTON_H, mouseX, mouseY);
      Color accent = DropdownStyle.accent();
  // short flash after a click, so the press is visible even when the action shows nothing else
      float press = Math.max(0.0F, 1.0F - (System.currentTimeMillis() - this.pressedAt) / 220.0F);
      Color fill = hover ? accent : new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 190);
      if (press > 0.0F) {
         fill = DropdownStyle.lerp(fill, DropdownStyle.lerp(accent, Color.WHITE, 0.35F), press);
      }
      DropdownStyle.round(bx, by, bw, BUTTON_H, BUTTON_H / 2.0F, fill);
      String name = DropdownStyle.trim(font, this.setting.getName(), bw - BUTTON_PAD * 2.0F);
      font.drawString(name, bx + (bw - font.getStringWidth(name)) / 2.0F, DropdownStyle.textY(font, centerY), DropdownStyle.onAccent().getRGB());
   }

   @Override
   public void mouseClicked(int mouseX, int mouseY, int mouseButton) {
      DropdownFont font = DropdownStyle.small();
      if (mouseButton == 0 && MouseUtil.isHovered2(this.buttonX(font), this.buttonY(), this.buttonWidth(font), BUTTON_H, mouseX, mouseY)) {
         this.pressedAt = System.currentTimeMillis();
         this.setting.press();
      }
   }

   @Override
   public boolean isVisible() {
      return this.setting.canDisplay();
   }
}
