// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown.component.impl;


import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import wtf.moonlight.gui.click.Component;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.util.render.animations.advanced.Direction;
import wtf.moonlight.util.render.animations.advanced.impl.EaseOutSine;

/** 单选模式：所有选项以芯片平铺，当前项填充主题色。 */
public class ModeComponent extends Component {
   private final ListValue setting;
   private final Map<String, EaseOutSine> select = new HashMap<>();

   public ModeComponent(ListValue setting) {
      this.setting = setting;
   }

   private List<String> modes() {
      return Arrays.asList(this.setting.getModes());
   }

   @Override
   public float getHeight() {
      return Chips.height(Chips.layout(this.modes(), this.getX(), this.getY(), this.getWidth()), this.getY());
   }

   @Override
   public void drawScreen(int mouseX, int mouseY) {
      Chips.drawLabel(this.setting.getName(), this.getX(), this.getY(), this.getWidth());
      List<String> modes = this.modes();
      List<float[]> rects = Chips.layout(modes, this.getX(), this.getY(), this.getWidth());

      for (int i = 0; i < modes.size(); i++) {
         String mode = modes.get(i);
         float[] r = rects.get(i);
         EaseOutSine anim = this.select.computeIfAbsent(mode, k -> {
            EaseOutSine a = new EaseOutSine(200, 1.0);
            a.setDirection(this.setting.is(k) ? Direction.FORWARDS : Direction.BACKWARDS);
            return a;
         });
         anim.setDirection(this.setting.is(mode) ? Direction.FORWARDS : Direction.BACKWARDS);
         Chips.drawChip(mode, r, (float)anim.getOutput(), DropdownStyle.hovered(r[0], r[1], r[2], r[3], mouseX, mouseY));
      }
   }

   @Override
   public void mouseClicked(int mouseX, int mouseY, int mouse) {
      if (mouse != 0) {
         return;
      }

      List<String> modes = this.modes();
      List<float[]> rects = Chips.layout(modes, this.getX(), this.getY(), this.getWidth());
      for (int i = 0; i < modes.size(); i++) {
         if (Chips.inside(rects.get(i), mouseX, mouseY)) {
            this.setting.setValue(modes.get(i));
            return;
         }
      }
   }

   @Override
   public boolean isVisible() {
      return this.setting.canDisplay();
   }
}
