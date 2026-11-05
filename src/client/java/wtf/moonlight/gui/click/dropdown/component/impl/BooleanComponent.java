// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown.component.impl;


import java.awt.Color;
import wtf.moonlight.gui.click.Component;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.gui.click.dropdown.DropdownFont;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.util.render.MouseUtil;
import wtf.moonlight.util.render.RoundedUtil;
import wtf.moonlight.util.render.animations.advanced.Direction;
import wtf.moonlight.util.render.animations.advanced.impl.SmoothStepAnimation;

/** 布尔设置：左侧名称，右侧开关；整行可点击。 */
public class BooleanComponent extends Component {
   private static final float SWITCH_W = 16.0F;
   private static final float SWITCH_H = 9.0F;
   private final BoolValue setting;
   private final SmoothStepAnimation toggleAnimation = new SmoothStepAnimation(175, 1.0);

   public BooleanComponent(BoolValue setting) {
      this.setting = setting;
      this.toggleAnimation.setDirection(setting.get() ? Direction.FORWARDS : Direction.BACKWARDS);
      this.setHeight(DropdownStyle.SET_ROW_H);
   }

   @Override
   public void drawScreen(int mouseX, int mouseY) {
      this.toggleAnimation.setDirection(this.setting.get() ? Direction.FORWARDS : Direction.BACKWARDS);
      float t = (float)this.toggleAnimation.getOutput();
      boolean hover = DropdownStyle.hovered(this.getX(), this.getY(), this.getWidth(), this.getHeight(), mouseX, mouseY);
      float centerY = this.getY() + this.getHeight() / 2.0F;
      DropdownFont font = DropdownStyle.label();
      float switchX = this.getX() + this.getWidth() - DropdownStyle.SET_PAD - SWITCH_W;
      String name = DropdownStyle.trim(font, this.setting.getName(), switchX - this.getX() - DropdownStyle.SET_PAD - 4.0F);
      Color text = DropdownStyle.lerp(hover ? DropdownStyle.TEXT : DropdownStyle.TEXT_DIM, DropdownStyle.TEXT, t);
      font.drawString(name, this.getX() + DropdownStyle.SET_PAD, DropdownStyle.textY(font, centerY), text.getRGB());
      float switchY = centerY - SWITCH_H / 2.0F;
      Color off = DropdownStyle.white(hover ? 52 : 38);
      DropdownStyle.round(switchX, switchY, SWITCH_W, SWITCH_H, SWITCH_H / 2.0F, DropdownStyle.lerp(off, DropdownStyle.accent(), t));
      float knob = SWITCH_H - 2.0F;
      float knobX = switchX + 1.0F + (SWITCH_W - knob - 2.0F) * t;
      DropdownStyle.round(knobX, switchY + 1.0F, knob, knob, knob / 2.0F, DropdownStyle.lerp(new Color(200, 200, 205), Color.WHITE, t));
   }

   @Override
   public void mouseClicked(int mouseX, int mouseY, int mouseButton) {
      if (mouseButton == 0 && MouseUtil.isHovered2(this.getX(), this.getY(), this.getWidth(), this.getHeight(), mouseX, mouseY)) {
         this.setting.set(!this.setting.get());
      }
   }

   @Override
   public boolean isVisible() {
      return this.setting.canDisplay();
   }
}
