// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown.component.impl;

import net.minecraft.util.Mth;

import java.awt.Color;
import wtf.moonlight.gui.click.Component;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.gui.click.dropdown.DropdownFont;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MathUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;

/** 数值滑条：上行名称 + 当前值，下行细轨道；可点击轨道任意位置并拖动。 */
public class SliderComponent extends Component {
   static final float LABEL_H = 13.0F;
   static final float TRACK_Y = 16.0F;
   static final float TRACK_H = 2.0F;
   static final float HEIGHT = 23.0F;
   private final SliderValue setting;
   private float anim = -1.0F;
   private boolean dragging;

   public SliderComponent(SliderValue setting) {
      this.setting = setting;
      this.setHeight(HEIGHT);
   }

   private float trackX() {
      return this.getX() + DropdownStyle.SET_PAD;
   }

   private float trackW() {
      return this.getWidth() - DropdownStyle.SET_PAD * 2.0F;
   }

   private float fraction() {
      float range = this.setting.getMax() - this.setting.getMin();
      return range <= 0.0F ? 0.0F : Mth.clamp((this.setting.getValue() - this.setting.getMin()) / range, 0.0F, 1.0F);
   }

   @Override
   public void drawScreen(int mouseX, int mouseY) {
      if (this.dragging) {
         float ratio = Mth.clamp((mouseX - this.trackX()) / this.trackW(), 0.0F, 1.0F);
         double value = this.setting.getMin() + ratio * (this.setting.getMax() - this.setting.getMin());
         this.setting.setValue((float)MathUtil.incValue(value, this.setting.getIncrement()));
      }

      boolean hover = this.dragging || DropdownStyle.hovered(this.getX(), this.getY(), this.getWidth(), this.getHeight(), mouseX, mouseY);
      float target = this.trackW() * this.fraction();
      // 拖动时滑块紧跟鼠标（不再追赶缓动），松开或外部改值时才平滑过渡
      this.anim = this.anim < 0.0F || this.dragging ? target : RenderUtil.animate(this.anim, target, 18.0F);
      drawRow(this, this.setting.getName(), DropdownStyle.format(this.setting.getValue(), this.setting.getIncrement()), hover, this.dragging);
      float trackY = this.getY() + TRACK_Y;
      DropdownStyle.round(this.trackX(), trackY, this.trackW(), TRACK_H, TRACK_H / 2.0F, DropdownStyle.white(hover ? 34 : 24));
      if (this.anim > 0.5F) {
         DropdownStyle.round(this.trackX(), trackY, this.anim, TRACK_H, TRACK_H / 2.0F, DropdownStyle.accent());
      }

      drawKnob(this.trackX() + this.anim, trackY + TRACK_H / 2.0F, hover);
   }

   /** 名称 + 右对齐数值，名称过长时截断给数值让位。 */
   static void drawRow(Component c, String name, String value, boolean hover) {
      drawRow(c, name, value, hover, false);
   }

   /** active = 正在拖动：数值用主题色，实时反馈。 */
   static void drawRow(Component c, String name, String value, boolean hover, boolean active) {
      DropdownFont font = DropdownStyle.label();
      float centerY = c.getY() + LABEL_H / 2.0F + 1.0F;
      float valueW = font.getStringWidth(value);
      float right = c.getX() + c.getWidth() - DropdownStyle.SET_PAD;
      Color valueColor = active ? DropdownStyle.accent() : hover ? DropdownStyle.TEXT : DropdownStyle.TEXT_DIM;
      font.drawString(value, right - valueW, DropdownStyle.textY(font, centerY), valueColor.getRGB());
      String shown = DropdownStyle.trim(font, name, right - valueW - 6.0F - (c.getX() + DropdownStyle.SET_PAD));
      font.drawString(shown, c.getX() + DropdownStyle.SET_PAD, DropdownStyle.textY(font, centerY), DropdownStyle.TEXT_DIM.getRGB());
   }

   static void drawKnob(float cx, float cy, boolean active) {
      float size = active ? 7.0F : 6.0F;
      DropdownStyle.round(cx - size / 2.0F, cy - size / 2.0F, size, size, size / 2.0F, Color.WHITE);
   }

   @Override
   public void mouseClicked(int mouseX, int mouseY, int mouseButton) {
      float trackY = this.getY() + TRACK_Y;
      if (mouseButton == 0
         && mouseX >= this.getX()
         && mouseX <= this.getX() + this.getWidth()
         && mouseY >= trackY - 5.0F
         && mouseY <= trackY + TRACK_H + 5.0F) {
         this.dragging = true;
      }
   }

   @Override
   public void mouseReleased(int mouseX, int mouseY, int state) {
      if (state == 0) {
         this.dragging = false;
      }
   }

   @Override
   public boolean isVisible() {
      return this.setting.canDisplay();
   }
}
