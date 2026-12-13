package wtf.moonlight.module.values;

import java.awt.Color;
import java.util.Optional;
import java.util.function.Supplier;
import wtf.moonlight.module.Module;

public abstract class Value {
   private final String name;
   public Supplier<Boolean> visible;
   public Color color = Color.WHITE;

   public Value(String name, Module module, Supplier<Boolean> visible) {
      this.name = name;
      this.visible = visible;
      Optional.ofNullable(module).ifPresent(m -> m.addValue(this));
   }

   public Boolean canDisplay() {
      return this.visible.get();
   }

   public String getName() {
      return this.name;
   }

   public Color getColor() {
      return this.color;
   }

   public Supplier<Boolean> getVisible() {
      return this.visible;
   }

  /** 当前值是否等于声明时的默认值（ClickGUI 的"已修改"标记）。不支持还原的类型恒为 true。 */
   public boolean isDefault() {
      return true;
   }

  /** 还原为声明时的默认值（ClickGUI 右键设置项）。不支持还原的类型什么都不做。 */
   public void reset() {
   }
}
