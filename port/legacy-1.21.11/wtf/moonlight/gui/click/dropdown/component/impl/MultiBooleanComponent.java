// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown.component.impl;


import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import wtf.moonlight.gui.click.Component;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.MultiBoolValue;
import wtf.moonlight.util.render.animations.advanced.Direction;
import wtf.moonlight.util.render.animations.advanced.impl.EaseOutSine;

/** 多选：与单选同样的芯片样式，可同时选中多个。 */
public class MultiBooleanComponent extends Component {
   private final MultiBoolValue setting;
   private final Map<BoolValue, EaseOutSine> select = new HashMap<>();

   public MultiBooleanComponent(MultiBoolValue setting) {
      this.setting = setting;
   }

   /** 只显示可见的子选项（子 BoolValue 的 visible 条件，例如 Scaffold 的 Movement Fix 只在 Unfair Smart Center 下出现）。
    * 配置的保存/读取仍用全部选项，隐藏的选项值不会丢。 */
   private List<BoolValue> visibleValues() {
      List<BoolValue> visible = new ArrayList<>();
      for (BoolValue value : this.setting.getValues()) {
         if (value.canDisplay()) {
            visible.add(value);
         }
      }

      return visible;
   }

   private List<String> names() {
      List<String> names = new ArrayList<>();
      for (BoolValue value : this.visibleValues()) {
         names.add(value.getName());
      }

      return names;
   }

   @Override
   public float getHeight() {
      return Chips.height(Chips.layout(this.names(), this.getX(), this.getY(), this.getWidth()), this.getY());
   }

   @Override
   public void drawScreen(int mouseX, int mouseY) {
      Chips.drawLabel(this.setting.getName(), this.getX(), this.getY(), this.getWidth());
      List<BoolValue> values = this.visibleValues();
      List<float[]> rects = Chips.layout(this.names(), this.getX(), this.getY(), this.getWidth());

      for (int i = 0; i < values.size(); i++) {
         BoolValue value = values.get(i);
         float[] r = rects.get(i);
         EaseOutSine anim = this.select.computeIfAbsent(value, k -> {
            EaseOutSine a = new EaseOutSine(200, 1.0);
            a.setDirection(k.get() ? Direction.FORWARDS : Direction.BACKWARDS);
            return a;
         });
         anim.setDirection(value.get() ? Direction.FORWARDS : Direction.BACKWARDS);
         Chips.drawChip(value.getName(), r, (float)anim.getOutput(), DropdownStyle.hovered(r[0], r[1], r[2], r[3], mouseX, mouseY));
      }
   }

   @Override
   public void mouseClicked(int mouseX, int mouseY, int mouse) {
      if (mouse != 0) {
         return;
      }

      List<BoolValue> values = this.visibleValues();
      List<float[]> rects = Chips.layout(this.names(), this.getX(), this.getY(), this.getWidth());
      for (int i = 0; i < values.size(); i++) {
         if (Chips.inside(rects.get(i), mouseX, mouseY)) {
            values.get(i).set(!values.get(i).get());
            return;
         }
      }
   }

   @Override
   public boolean isVisible() {
      return this.setting.canDisplay();
   }
}
